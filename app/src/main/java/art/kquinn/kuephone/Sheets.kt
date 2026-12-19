package art.kquinn.kuephone

import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Every pop-up in KuePhone: a sheet that rises from the bottom, the Kue header on top (handle, the name in the
 * middle, one cross), pulled down to close (v28, 19 December 2026: the home screen menu down to eight, Tidy and Pages a tap in, Add for Kue panels on their own; v27, 19 December 2026: no held panel menu; v25, 19 December 2026: the card's Panels, from its hold menu too; v24, 19 December 2026: a health reading's week; v23, 18 December 2026: Rename on websites and shortcuts as on apps; v22, 17 December 2026: Undo sort leaves out apps since taken off; v21, 16 December 2026: an app's menu says which folder it is in; v20, 16 December 2026: the list of folders can be sorted; v19, 14 December 2026: the card's Settings picks phone or KuePhone settings; v18, 13 December 2026: room above an open folder's first row for the badges; v17, 13 December 2026: an open folder four across with room between, not six cramped; v16, 12 December 2026: no boxes round choices, the hold menu's yellow folder button gone (sorting is whole-app now); v15; v14). Choices are icons with a short word under each, four to a row.
 */
object Sheets {
    /** One choice in a sheet: its drawn icon, its short word, and what it does. */
    class Tile(val icon: String, val word: String, val action: () -> Unit)

    @Composable
    fun Show() {
        val now = Nav.sheet
        var last by remember { mutableStateOf<Sheet?>(null) }
        if (now != null) last = now
        val close = { Nav.sheet = null }
        BackHandler(enabled = now != null) { close() }
        // The dark wash behind: a tap on it closes the sheet.
        val still = Phone.reduceMotion
        AnimatedVisibility(visible = now != null, enter = if (still) androidx.compose.animation.EnterTransition.None else fadeIn(), exit = if (still) androidx.compose.animation.ExitTransition.None else fadeOut()) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f))
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClickLabel = "Close") { close() },
            )
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            AnimatedVisibility(
                visible = now != null,
                enter = if (still) androidx.compose.animation.EnterTransition.None else slideInVertically { it } + fadeIn(),
                exit = if (still) androidx.compose.animation.ExitTransition.None else slideOutVertically { it } + fadeOut(),
            ) {
                when (val s = now ?: last) {
                    is Sheet.AppMenu -> AppMenu(s)
                    is Sheet.FolderView -> FolderView(s.id)
                    is Sheet.FolderMenu -> FolderMenu(s.id)
                    Sheet.MostUsed -> MostUsed()
                    is Sheet.HealthWeek -> HealthSheet.Show(s.key)
                    is Sheet.CardPanels -> PanelsSheet.Show(s.open)
                    is Sheet.FolderStyle -> More.FolderStyle(s.id)
                    is Sheet.FolderPick -> More.FolderPick(s.id)
                    is Sheet.WidgetMenu -> WidgetMenu(s.widgetId)
                    Sheet.HomeMenu -> HomeMenu()
                    is Sheet.HomeGroup -> HomeGroup(s.which)
                    Sheet.AddPanel -> PanelsSheet.Add()
                    Sheet.WidgetPicker -> WidgetPicker(null)
                    is Sheet.ShutterPicker -> WidgetPicker(s.key)
                    is Sheet.Shutter -> More.Shutter(s.key, s.widgetId)
                    is Sheet.PickFolder -> PickFolder(s.key)
                    is Sheet.Rename -> Rename(s)
                    is Sheet.Gesture -> More.Gesture(s.name)
                    is Sheet.GestureApp -> More.GestureApp(s.name)
                    Sheet.SortAsk -> More.SortAsk()
                    Sheet.IconPacks -> More.IconPacks()
                    Sheet.HiddenApps -> More.HiddenApps()
                    Sheet.FeedEdit -> More.FeedEdit()
                    Sheet.ResetAsk -> More.ResetAsk()
                    is Sheet.Note -> More.NoteEdit(s.index)
                    Sheet.SearchBrowser -> More.SearchBrowser()
                    Sheet.ProfilePick -> More.ProfilePick()
                    Sheet.ProfileAdd -> More.ProfileAdd()
                    is Sheet.ProfileEdit -> More.ProfileEdit(s.name)
                    Sheet.NoDots -> More.NoDots()
                    is Sheet.AddWeb -> More.AddWeb(s.address)
                    Sheet.Weather -> KueCard.WeekSheet()
                    Sheet.WeatherPlace -> KueCard.PlaceSheet()
                    Sheet.SettingsPick -> SettingsPick()
                    Sheet.CardCalendars -> Frame("Calendars on the card") { Feed.CalendarChoices(K.look) }
                    is Sheet.FileApp -> More.FileApp(s.key, s.queue)
                    null -> {}
                }
            }
        }
    }

    /** The sheet itself: the Kue header (pull it down to close), then [content]. */
    @Composable
    fun Frame(
        title: String, end: (@Composable () -> Unit)? = null, onBounds: ((androidx.compose.ui.geometry.Rect) -> Unit)? = null,
        full: Boolean = false, content: @Composable () -> Unit,
    ) {
        var pulled by remember { mutableFloatStateOf(0f) }
        val closeAt = with(LocalDensity.current) { 110.dp.toPx() }
        val screen = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp
        val maxHeight = (screen * if (full) 1f else 0.85f).dp
        Column(
            Modifier.fillMaxWidth().heightIn(min = if (full) (screen * 0.92f).dp else 0.dp, max = maxHeight)
                .graphicsLayer { translationY = pulled }
                .clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(K.Panel.copy(alpha = maxOf(Phone.panelAlpha, 0.9f)))
                .border(1.dp, K.Edge, RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp))
                // Taps inside the sheet stay in it.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
                .then(if (onBounds != null) Modifier.onGloballyPositioned { onBounds(it.boundsInRoot()) } else Modifier)
                .navigationBarsPadding().imePadding(),
        ) {
            Column(
                Modifier.fillMaxWidth().draggable(
                    orientation = Orientation.Vertical,
                    state = rememberDraggableState { d -> pulled = (pulled + d).coerceAtLeast(0f) },
                    onDragStopped = { v ->
                        if (pulled > closeAt || v > 1500f) Nav.sheet = null
                        pulled = 0f
                    },
                ),
            ) {
                Box(Modifier.fillMaxWidth().height(KueSettings.HANDLE_STRIP), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(width = 44.dp, height = 5.dp).clip(RoundedCornerShape(3.dp)).background(K.Soft.copy(alpha = 0.6f)))
                }
                Box(Modifier.fillMaxWidth().heightIn(min = KueSettings.TITLE_ROW).padding(start = 12.dp, end = 12.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Text(
                        title, color = K.Ink, fontSize = KueSettings.TITLE_SP.sp, fontFamily = K.Poppins, fontWeight = FontWeight.SemiBold,
                        textAlign = TextAlign.Center, modifier = Modifier.padding(horizontal = 56.dp),
                    )
                    if (end != null) Box(Modifier.align(Alignment.CenterStart)) { end() }
                    Box(Modifier.align(Alignment.CenterEnd)) { KueSettings.CloseButton(K.look) { Nav.sheet = null } }
                }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 14.dp, end = 14.dp, bottom = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
            }
        }
    }

    /** Choices as Kue boxes with an icon and a short word, at most four across, rows shared evenly. */
    @Composable
    fun Tiles(tiles: List<Tile>) {
        if (tiles.isEmpty()) return
        val rows = (tiles.size + 3) / 4
        val per = (tiles.size + rows - 1) / rows
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            for (row in tiles.chunked(per)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
                    for (t in row) {
                        Column(
                            // No box (Kevin, 12 December 2026: no clunky box buttons on a phone): the icon and its word.
                            Modifier.weight(1f).heightIn(min = 64.dp).clip(RoundedCornerShape(14.dp))
                                .clickable(role = Role.Button, onClickLabel = t.word, onClick = t.action).padding(vertical = 8.dp, horizontal = 2.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            KueSettings.Icon(t.icon, 26.dp, K.Ink)
                            Spacer(Modifier.height(6.dp))
                            Words(t.word, 12, K.Ink, modifier = Modifier.fillMaxWidth().padding(horizontal = 2.dp), center = true)
                        }
                    }
                    // A short last row keeps the same tile width, centred.
                    repeat(per - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    /** A row that goes somewhere: a picture or icon, words, and a chevron. */
    @Composable
    fun SettingsPick() {
        val context = androidx.compose.ui.platform.LocalContext.current
        Frame("Settings") {
            LinkRow("Phone settings", { KueSettings.Icon(KueSettings.Icons.GEAR, 24.dp, K.Ink, 1.8f) }) { Nav.sheet = null; KueCard.openPhoneSettings(context) }
            LinkRow("KuePhone settings", { KueSettings.Icon(KueSettings.Icons.HUB, 24.dp, K.Ink, 1.8f) }) { Nav.sheet = null; Nav.settings = true }
        }
    }

    @Composable
    fun LinkRow(text: String, picture: @Composable () -> Unit, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            picture()
            Spacer(Modifier.width(12.dp))
            Words(text, 15, modifier = Modifier.weight(1f))
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 18.dp, K.Soft)
        }
    }

    // ---- The sheets ---------------------------------------------------------------------------------------------

    @Composable
    private fun AppMenu(s: Sheet.AppMenu) {
        val context = LocalContext.current
        val entry = Apps.byKey[s.key]
        val pin = Pins.isPin(s.key)
        if (entry == null && !pin) { LaunchedEffect(Unit) { Nav.sheet = null }; return }
        val layout = Store.layout
        val onHome = layout.where(AppItem(s.key).id) != null
        val shortcuts by produceState(emptyList<android.content.pm.ShortcutInfo>(), s.key) {
            value = if (entry == null) emptyList() else withContext(Dispatchers.IO) { Apps.shortcuts(context, entry) }
        }
        val builtIn = remember(s.key) { entry != null && Apps.builtIn(context, entry) }
        val notes = entry?.let { Dots.notes[it.pkg] }.orEmpty()
        val locked = Phone.layoutLocked
        val folder = layout.folderOf(s.key)
        Frame(Apps.labelOf(s.key)) {
            // Which folder the app is in (Kevin, 16 December 2026: "App info should say what folder"); tap to change it.
            if (entry != null) {
                val words = "Folder: " + (folder?.name ?: "none")
                val picture: @Composable () -> Unit = { if (folder != null) FolderIcon(folder, 32.dp) else KueSettings.Icon(PhoneIcons.FOLDER, 26.dp, K.KueBlue) }
                if (!locked) LinkRow(words, picture) { Nav.sheet = Sheet.PickFolder(s.key) }
                else Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    picture()
                    Spacer(Modifier.width(12.dp))
                    Words(words, 15)
                }
            }
            // The app's notifications first: tap one to open it, or clear it (Niagara does this).
            for (n in notes) androidx.compose.runtime.key(n.key) {
                Row(
                    Modifier.fillMaxWidth()
                        .clickable(role = Role.Button) { Nav.sheet = null; Nav.drawer = false; Dots.open(context, n) }.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        // Hide notification words (Privacy Centre): only that there is one shows.
                        if (Phone.hideWords) Words("Notification · words hidden", 14, K.Soft)
                        else {
                            if (n.title.isNotEmpty()) Words(n.title, 14, bold = true)
                            if (n.text.isNotEmpty()) Words(n.text.take(160), 13, K.Soft)
                        }
                    }
                    if (n.clearable) IconButton(PhoneIcons.CLEAR, "Clear") { Dots.clear(n) }
                }
            }
            // Then the app's own shortcuts (once KuePhone is the home screen, Android hands them over).
            for (sc in shortcuts) androidx.compose.runtime.key(sc.id) {
                val icon by produceState<ImageBitmap?>(null, sc.id) { value = withContext(Dispatchers.IO) { Apps.shortcutIcon(context, sc, 96) } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        LinkRow(sc.shortLabel?.toString() ?: sc.id, picture = {
                            val bmp = icon
                            if (bmp != null) Image(bmp, null, Modifier.size(32.dp)) else KueSettings.Icon(KueSettings.Icons.OPEN, 24.dp, K.KueBlue)
                        }) { Nav.sheet = null; Nav.drawer = false; Apps.openShortcut(context, sc) }
                    }
                    IconButton(PhoneIcons.PIN, "Put on the home screen") { Nav.sheet = null; Nav.drawer = false; Apps.pinShortcut(context, sc) }
                }
            }
            val tiles = ArrayList<Tile>()
            if (s.folderId != null && !locked) tiles += Tile(KueSettings.Icons.BACK, "Take out") { Store.update { it.outOfFolder(s.key, s.folderId) }; Nav.sheet = null }
            if (!onHome) tiles += Tile(PhoneIcons.HOME_ADD, "Add to home") {
                Store.update { KueCard.addNew(it, s.key) }
                Nav.sheet = null
                Nav.drawer = false
                Ui.say(Apps.labelOf(s.key) + " is " + KueCard.whereIs(s.key))
            }
            if (onHome && !locked) tiles += Tile(KueSettings.Icons.CROSS, "Remove") { Store.update { it.remove(AppItem(s.key).id) }; Nav.sheet = null }
            // Tick several apps and folders to move them together.
            if (onHome && !locked && !s.fromDrawer) tiles += Tile(KueSettings.Icons.TICK, "Select") {
                Pick.start(AppItem(s.key).id)
                Nav.sheet = null
                Ui.say("Tap other apps and folders to tick them too")
            }
            // A website or shortcut; an app's folder is at the top.
            if (!locked && entry == null) tiles += Tile(PhoneIcons.FOLDER, "Folder") { Nav.sheet = Sheet.PickFolder(s.key) }
            // In and out of the Kue card's rows of apps.
            val appId = AppItem(s.key).id
            if (onHome && !locked && !s.fromDrawer && Phone.cardApps && layout.widgets.any { it.widgetId == KueCard.ID }) {
                if (appId in layout.cardItems) tiles += Tile(KueSettings.Icons.BACK, "Out of the card") { Store.update { it.outOfCard(appId) }; Nav.sheet = null }
                else tiles += Tile(KueSettings.Icons.KUE, "Into the card") { Store.update { it.intoCard(appId) }; Nav.sheet = null; Ui.say(Apps.labelOf(s.key) + " is in the Kue card") }
            }
            // Websites and shortcuts too (Kevin, 18 December 2026, 02:53, on his MySite shortcut: "Rename app").
            tiles += Tile(KueSettings.Icons.EDIT, "Rename") { Nav.sheet = Sheet.Rename(key = s.key) }
            if (entry != null) {
                val shutter = layout.shutters[s.key]
                tiles += Tile(PhoneIcons.WIDGET, if (shutter == null) "Pop-up widget" else "Change pop-up") { Nav.sheet = Sheet.ShutterPicker(s.key) }
                if (shutter != null) tiles += Tile(PhoneIcons.CLEAR, "No pop-up") {
                    Widgets.delete(shutter)
                    Store.update { it.shutter(s.key, null) }
                    Nav.sheet = null
                }
                val isLocked = s.key in Phone.locked
                tiles += Tile(if (isLocked) PhoneIcons.UNLOCK else KueSettings.Icons.LOCK, if (isLocked) "Unlock" else "Lock") {
                    if (isLocked) Guard.ask("Unlock " + entry.label) { Phone.lock(s.key, false); Ui.say(entry.label + " opens without asking") }
                    else { Phone.lock(s.key, true); Ui.say(entry.label + " asks for your fingerprint or screen lock") }
                    Nav.sheet = null
                }
                val dotsOff = entry.pkg in Phone.noDots
                tiles += Tile(KueSettings.Icons.DOT, if (dotsOff) "Dots on" else "Dots off") {
                    Phone.chooseNoDots(entry.pkg, !dotsOff)
                    Nav.sheet = null
                    Ui.say(if (dotsOff) entry.label + " shows its notification dot again" else entry.label + " shows no notification dot")
                }
                if (s.fromDrawer) {
                    val hidden = s.key in Phone.hidden
                    tiles += Tile(if (hidden) PhoneIcons.SHOW else PhoneIcons.HIDE, if (hidden) "Show" else "Hide") {
                        Phone.hide(s.key, !hidden)
                        Nav.sheet = null
                        Ui.say(if (hidden) entry.label + " shows in All apps again" else entry.label + " is hidden. Search still finds it.")
                    }
                }
                tiles += Tile(KueSettings.Icons.INFO, "App info") { Nav.sheet = null; Apps.details(context, entry) }
                if (!builtIn) tiles += Tile(KueSettings.Icons.BIN, "Uninstall") { Nav.sheet = null; Apps.uninstall(context, entry) }
            }
            Tiles(tiles)
            if (shortcuts.isEmpty() && entry != null && !Nav.isHome) Words("The app's own shortcuts show here once KuePhone is your home screen.", 12, K.Soft)
        }
    }

    @Composable
    private fun FolderView(id: String) {
        val folder = Store.layout.folder(id)
        if (folder == null) { LaunchedEffect(Unit) { Nav.sheet = null }; return }
        // One fewer across than the home screen, as Microsoft Launcher's folders (four across with five on the home screen).
        // Four across with room between (Kevin, 13 December 2026, 00:45: "less cramped up"; six across had them touching).
        val across = (minOf(Phone.columns, 5) - 1).coerceIn(3, 4)
        Frame(
            folder.name,
            end = { IconButton(PhoneIcons.PALETTE, "Change the folder") { Nav.sheet = Sheet.FolderStyle(id) } },
            onBounds = { Drags.folderArea = it },
            full = Phone.folderFull,
        ) {
            @Composable
            fun grid(apps: List<String>) {
                // Room above the first row for the count badges, which sit up off the icons' corners (Kevin, 13 December
                // 2026, 18:52: "1s cut off at top").
                Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (row in apps.chunked(across)) {
                        Row(Modifier.fillMaxWidth()) {
                            for (k in row) androidx.compose.runtime.key(k) {
                                Home.Cell(AppItem(k), null, 0, labels = true, modifier = Modifier.weight(1f), inFolder = id, onOpened = { Nav.sheet = null })
                            }
                            repeat(across - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
            val perPage = across * 4
            if (Phone.folderPages && folder.apps.size > perPage) {
                // Pages of apps, swiped sideways, with dots.
                val chunks = folder.apps.chunked(perPage)
                val pager = androidx.compose.foundation.pager.rememberPagerState { chunks.size }
                androidx.compose.foundation.pager.HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth()) { p -> grid(chunks[p]) }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    for (i in chunks.indices) Box(
                        Modifier.padding(horizontal = 3.dp).size(if (i == pager.currentPage) 8.dp else 6.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(K.Ink.copy(alpha = if (i == pager.currentPage) 0.95f else 0.4f)),
                    )
                }
            } else grid(folder.apps)
            if (!Phone.layoutLocked) Words("Hold and drag an app to move it. Drop it outside to put it on the home screen too.", 12, K.Soft)
            Button("Choose its apps", modifier = Modifier.fillMaxWidth(), icon = KueSettings.Icons.PLUS) { Nav.sheet = Sheet.FolderPick(id) }
        }
    }

    /**
     * The "Most used" folder opened (Kevin, 16 December 2026): the apps opened most, four across. KuePhone fills it, so
     * nothing is dragged in or out; hold an app for its menu.
     */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    @Composable
    private fun MostUsed() {
        val context = LocalContext.current
        // As it stood when opened, so nothing moves under the finger.
        val apps = remember { Phone.mostUsed(KueCard.MOST_USED) }
        Frame("Most used", full = Phone.folderFull) {
            if (apps.isEmpty()) Words("Fills itself as you open apps.", 14, K.Soft)
            Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                for (row in apps.chunked(4)) Row(Modifier.fillMaxWidth()) {
                    for (k in row) Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).combinedClickable(
                            onClickLabel = "Open", onLongClickLabel = "Menu",
                            onLongClick = { Nav.sheet = Sheet.AppMenu(k, null, true) },
                            onClick = { Nav.sheet = null; Apps.open(context, k) },
                        ).padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val count = if (Phone.dots) Home.countFor(k) else 0
                        // Room round the icon for its count, which stands off the corner.
                        Box(Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp)) {
                            AppIcon(k, Phone.iconDp.dp)
                            if (count > 0) Home.Badge(count, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-8).dp))
                        }
                        Spacer(Modifier.height(4.dp))
                        Home.Label(Apps.labelOf(k), 2)
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }

    @Composable
    private fun FolderMenu(id: String) {
        val folder = Store.layout.folder(id)
        if (folder == null) { LaunchedEffect(Unit) { Nav.sheet = null }; return }
        val locked = Phone.layoutLocked
        Frame(folder.name) {
            // The few things done most, one row (Kevin, 10 December 2026: "less buttons, app spec only"); A to Z, Take
            // apart and Select are in Customise. Tapping the folder opens it.
            val tiles = arrayListOf(
                Tile(PhoneIcons.PALETTE, "Customise") { Nav.sheet = Sheet.FolderStyle(id) },
                Tile(KueSettings.Icons.PLUS, "Choose apps") { Nav.sheet = Sheet.FolderPick(id) },
            )
            // Misc only: go through its apps one at a time, choosing each one's folder (Kevin, 10 December 2026: the sort
            // "missed a lot").
            if (!locked && folder.name.trim().equals(Categories.MISC, true) && folder.apps.isNotEmpty()) {
                tiles += Tile(PhoneIcons.SORT_FOLDERS, "File each app") { Nav.sheet = Sheet.FileApp(folder.apps[0], folder.apps.drop(1)) }
            }
            if (!locked) {
                if (Phone.cardApps && Store.layout.widgets.any { it.widgetId == KueCard.ID }) {
                    if (id in Store.layout.cardItems) tiles += Tile(KueSettings.Icons.BACK, "Out of the card") { Store.update { it.outOfCard(id) }; Nav.sheet = null }
                    else tiles += Tile(KueSettings.Icons.KUE, "Into the card") { Store.update { it.intoCard(id) }; Nav.sheet = null; Ui.say(folder.name + " is in the Kue card") }
                }
                tiles += Tile(KueSettings.Icons.CROSS, "Remove") {
                    Store.update { it.remove(id) }
                    Nav.sheet = null
                    Ui.say(folder.name + " taken off the home screen. Its apps are still in All apps.")
                }
            }
            Tiles(tiles)
        }
    }

    private fun step(s: WidgetSlot): Int = if (s.page >= 0 && Home.rowDp > 0f) kotlin.math.round(Home.rowDp).toInt() else Layout.WIDGET_STEP_DP

    @Composable
    private fun WidgetMenu(widgetId: Int) {
        val context = LocalContext.current
        val info = remember(widgetId) { Widgets.info(widgetId) }
        val card = widgetId == KueCard.ID
        val name = if (card) "Kue card" else info?.loadLabel(context.packageManager)?.toString() ?: "Widget"
        val slot = Store.layout.widgets.firstOrNull { it.widgetId == widgetId }
        Frame(name) {
            if (slot != null) Words(
                slot.widthPct.toString() + "% wide · " + slot.heightDp + " high · " + when (slot.page) {
                    Layout.DOCK_PAGE -> "in the dock"
                    Layout.FEED_PAGE -> "on the feed"
                    else -> "page " + (slot.page + 1)
                },
                13, K.Soft,
            )
            Words("Tip: hold a widget and drag it to move it to another place, page, the feed or the dock.", 12, K.Soft)
            val pages = Store.layout.pageCount.coerceAtLeast(1)
            // The Kue card with apps in it runs its page's full length: no resizing (its rows are set in Settings › Kue card).
            val fixed = card && Phone.cardApps && (slot?.page ?: -1) >= 0
            if (fixed) Words("The card runs the full page while it holds apps. Rows and app size: Settings › Kue card.", 12, K.Soft)
            val tiles = arrayListOf(
                Tile(PhoneIcons.RESIZE, "Resize") { Nav.sheet = null; Nav.goToPage = slot?.page?.takeIf { it != Layout.DOCK_PAGE }; Nav.resizing = widgetId },
                Tile(PhoneIcons.SHORTER, "Fit to content") {
                    // The Kue card has three sizes: time and weather; plus events; plus steps. Fit gives it all three.
                    val h = if (card) KueCard.FULL_DP else Widgets.contentHeightDp(widgetId)
                    if (h == null || slot == null) Ui.say("This widget doesn't say how tall it is. Use Resize.")
                    else { Store.update { it.sizeWidget(widgetId, h, slot.widthPct) }; Ui.say("Fitted to its content: $h high"); Nav.sheet = null }
                },
                // On a home page a step is one row; on the feed and in the dock, 40 dp.
                Tile(PhoneIcons.TALLER, "Taller") { slot?.let { s2 -> Store.update { it.sizeWidget(widgetId, s2.heightDp + step(s2), s2.widthPct) } } },
                Tile(PhoneIcons.SHORTER, "Shorter") { slot?.let { s2 -> Store.update { it.sizeWidget(widgetId, s2.heightDp - step(s2), s2.widthPct) } } },
                Tile(PhoneIcons.HALF, if ((slot?.widthPct ?: 100) > 50) "Half width" else "Full width") {
                    slot?.let { s2 -> Store.update { it.sizeWidget(widgetId, s2.heightDp, if (s2.widthPct > 50) 50 else 100) } }
                },
                Tile(PhoneIcons.UP, "Move up") { Store.update { it.moveWidget(widgetId, -1) } },
                Tile(PhoneIcons.DOWN, "Move down") { Store.update { it.moveWidget(widgetId, 1) } },
            )
            if (card) tiles += Tile(PhoneIcons.WIDGET, "Panels") { Nav.sheet = Sheet.CardPanels() }
            if (card) tiles += Tile(KueSettings.Icons.CALENDAR, "Calendars") { Nav.sheet = Sheet.CardCalendars }
            if (fixed) tiles.removeAll { it.word in setOf("Resize", "Fit to content", "Taller", "Shorter", "Half width", "Full width", "Move up", "Move down") }
            if (slot != null && slot.page > 0) tiles += Tile(KueSettings.Icons.BACK, "Page before") {
                Store.update { it.widgetPage(widgetId, slot.page - 1) }; Nav.goToPage = slot.page - 1; Nav.sheet = null
            }
            if (slot != null && slot.page == 0 && Phone.feedOn) tiles += Tile(KueSettings.Icons.BACK, "To the feed") {
                Store.update { it.widgetPage(widgetId, Layout.FEED_PAGE) }; Nav.goToPage = -1; Nav.sheet = null
            }
            if (slot != null && slot.page != Layout.DOCK_PAGE) tiles += Tile(PhoneIcons.APPS, "Into the dock") {
                Store.update { it.placeWidget(widgetId, Layout.DOCK_PAGE, null) }
                if (slot.heightDp > Layout.DOCK_WIDGET_DP) Store.update { it.sizeWidget(widgetId, Layout.DOCK_WIDGET_DP, slot.widthPct) }
                Nav.sheet = null
            }
            if (slot != null) tiles += Tile(KueSettings.Icons.CHEVRON, if (slot.page < 0) "To home screen" else if (slot.page + 1 < pages) "Next page" else "New page") {
                val to = if (slot.page < 0) 0 else slot.page + 1
                if (to >= pages) Store.update { it.newPage() }
                val g = Store.grid
                if (g != null) Store.update { it.placeWidgetAt(widgetId, Spot(to, 0, 0), g) } else Store.update { it.placeWidget(widgetId, to, null) }
                Nav.goToPage = to
                Nav.sheet = null
            }
            if (card) tiles += Tile(KueSettings.Icons.WEB, "Weather place") { Nav.sheet = Sheet.WeatherPlace }
            tiles += Tile(KueSettings.Icons.BIN, "Remove") {
                Widgets.delete(widgetId)
                Store.update { it.removeWidget(widgetId) }
                Nav.sheet = null
            }
            Tiles(tiles)
        }
    }

    @Composable
    private fun HomeMenu() {
        val context = LocalContext.current
        // Eight, two rows (Kevin, 19 December 2026: "Condense this"): the rest are a tap further in, or in Settings
        // (Profiles, Gestures), or a swipe away (All apps).
        Frame("Home screen") {
            Tiles(
                listOf(
                    Tile(KueSettings.Icons.PLUS, "Add") { Nav.sheet = Sheet.AddPanel },
                    Tile(PhoneIcons.WIDGET, "Widgets") { Nav.sheet = Sheet.WidgetPicker },
                    Tile(PhoneIcons.WALLPAPER, "Wallpaper") {
                        Nav.sheet = null
                        runCatching { context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Wallpaper").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                    Tile(PhoneIcons.PALETTE, "Icons") { Nav.sheet = Sheet.IconPacks },
                    Tile(PhoneIcons.SORT_FOLDERS, "Tidy") { Nav.sheet = Sheet.HomeGroup("tidy") },
                    Tile(KueSettings.Icons.DOCUMENT, "Pages") { Nav.sheet = Sheet.HomeGroup("pages") },
                    Tile(if (Phone.layoutLocked) PhoneIcons.UNLOCK else KueSettings.Icons.LOCK, if (Phone.layoutLocked) "Unlock" else "Lock layout") {
                        Phone.chooseLayoutLocked(!Phone.layoutLocked)
                        Nav.sheet = null
                        Ui.say(if (Phone.layoutLocked) "Home screen locked: nothing moves until you unlock it" else "Home screen unlocked")
                    },
                    Tile(KueSettings.Icons.GEAR, "Settings") { Nav.sheet = null; Nav.settings = true },
                ),
            )
        }
    }

    /** The home screen menu's Tidy (sorting) and Pages, a tap in from it. */
    @Composable
    private fun HomeGroup(which: String) {
        if (which == "tidy") Frame("Tidy") {
            val tiles = arrayListOf(
                Tile(PhoneIcons.SORT_FOLDERS, "Sort apps") { Nav.sheet = Sheet.SortAsk },
                // Empty places left where apps were moved from stay put, and fill whole rows if enough pile up; this
                // closes them all up in one go (Kevin, 10 December 2026: "can't fit it and icons on page 1").
                Tile(KueSettings.Icons.SORT, "Close gaps") {
                    // Every app and folder, in its order on the screens, moves up into the free places from the first
                    // page on; widgets stay where they are; empty pages go.
                    Nav.sheet = null
                    val g = Store.grid
                    if (g != null) {
                        Phone.keepBeforeSort(Store.layout.toJson())
                        Store.update { it.packUp(g).copy(dock = it.dock.filter { d -> d !is Gap }) }
                        Report.note("closed up the gaps")
                        Ui.say("Gaps closed up. Tidy › Undo sort puts them back.")
                    }
                },
            )
            if (Phone.beforeSort() != null) tiles += Tile(PhoneIcons.UNDO, "Undo sort") {
                Layout.fromJson(Phone.beforeSort())?.let { old -> Store.update { now -> old.copy(widgets = now.widgets, shutters = now.shutters, panelWidgets = now.panelWidgets) } }
                Phone.keepBeforeSort(null)
                Host.clearGone()
                Nav.sheet = null
                Ui.say("Home screen put back as it was before the sort")
            }
            Tiles(tiles)
        } else Frame("Pages") {
            val tiles = arrayListOf(
                Tile(KueSettings.Icons.PLUS, "Add page") {
                    val n = Store.layout.pageCount
                    Store.update { it.newPage() }
                    Nav.goToPage = n
                    Nav.sheet = null
                    Ui.say("New page added. Drag apps, folders, widgets or panels on to it.")
                },
            )
            // The page showing can be taken away; what was on it moves to the page before.
            if (Store.layout.pageCount > 1 && !Phone.layoutLocked) tiles += Tile(PhoneIcons.CLEAR, "Remove page") {
                val page = Nav.page
                val g = Store.grid
                if (g != null) Store.update { it.removePageAt(page, g) }
                Nav.goToPage = (page - 1).coerceAtLeast(0)
                Nav.sheet = null
                Ui.say("Page removed. Anything on it moved to the page before.")
            }
            Tiles(tiles)
        }
    }
    }

    /** Every widget on the phone, by app: tap an app to see its widgets, tap a widget to put it on. */
    @Composable
    private fun WidgetPicker(forKey: String?) {
        val context = LocalContext.current
        val pkg = forKey?.let { Apps.byKey[it]?.pkg }
        val offers by produceState<List<Widgets.Offer>?>(null, pkg) {
            value = withContext(Dispatchers.IO) { Widgets.offers(context) }.let { all -> if (pkg == null) all else all.filter { it.pkg == pkg } }
        }
        var openApp by remember { mutableStateOf(pkg) }
        val feed = forKey == Feed.KEY
        Frame(if (forKey == null) "Add a widget" else if (feed) "Add a widget to the feed" else "Pop-up widget for " + Apps.labelOf(forKey)) {
            if (forKey != null && !feed) Words("Swipe up on the app's icon and this widget pops up over the home screen.", 13, K.Soft)
            // What is on the screens now, each with where it is: tap to be taken there, or take it off (Kevin, 10 December
            // 2026, on the Kue card: "Not there + how to turn off?").
            if (forKey == null || feed) {
                val placed = Store.layout.widgets
                if (placed.isNotEmpty()) {
                    Words("On your screens", 13, K.Soft)
                    for (w in placed) {
                        val wname = KueCard.widgetName(w.widgetId, context)
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 56.dp)
                                .clickable(role = Role.Button, onClickLabel = "Show") {
                                    Nav.home()
                                    Nav.goToPage = if (w.page == Layout.FEED_PAGE) -1 else if (w.page == Layout.DOCK_PAGE) null else w.page
                                    Ui.say(wname + " is " + KueCard.where(w.page))
                                }.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Words(wname, 15)
                                Words(KueCard.where(w.page).replaceFirstChar { it.uppercase() } + " · " + w.heightDp + " high", 12, K.Soft)
                            }
                            IconButton(KueSettings.Icons.BIN, "Take $wname off") {
                                Widgets.delete(w.widgetId)
                                Store.update { it.removePanelWidget(w.widgetId) }
                                Report.note("widget taken off from the list: " + (if (w.widgetId < 0) wname else "#" + w.widgetId) + " " + KueCard.where(w.page) + " " + w.heightDp + " dp")
                                Ui.say(wname + " taken off")
                            }
                        }
                    }
                    Words("Add a widget", 13, K.Soft)
                }
            }
            // KuePhone's own card first: time, weather, calendar and steps.
            if (forKey == null || feed) {
                val have = Store.layout.widgets.firstOrNull { it.widgetId == KueCard.ID }
                LinkRow(
                    if (have != null) "Kue card · show me where it is" else "Kue card · time, weather, calendar, steps",
                    picture = { KueSettings.Icon(KueSettings.Icons.KUE, 22.dp, K.Accent) },
                ) {
                    // Kevin, 10 December 2026: "Says Kue card is on screen but it's not". Now it is always taken to and
                    // shown; somewhere it can't be seen (the feed switched off, or its widgets hidden) it comes home.
                    val hidden = have != null && have.page == Layout.FEED_PAGE && (!Phone.feedOn || "widgets" in Phone.feedHidden)
                    if (have != null && !hidden) {
                        Nav.home()
                        Nav.goToPage = if (have.page == Layout.FEED_PAGE) -1 else if (have.page == Layout.DOCK_PAGE) null else have.page
                        Ui.say("The Kue card is " + KueCard.where(have.page) + ". Hold it to move it.")
                    } else {
                        if (hidden) Store.update { it.removeWidget(KueCard.ID) }
                        // On the page showing where there is room for it; if not, the next page with room, or a new one, so
                        // nothing is squeezed (Kevin: "if it hasn't room ... create a empty page").
                        val first = if (feed && Phone.feedOn && "widgets" !in Phone.feedHidden) Layout.FEED_PAGE else Nav.page
                        Store.update { it.addWidget(WidgetSlot(KueCard.ID, KueCard.FULL_DP, 100, first)) }
                        val page = Store.layout.widgets.firstOrNull { it.widgetId == KueCard.ID }?.page ?: first
                        Report.note("kue card on page " + page)
                        if (Phone.weatherPlace.isEmpty() && context.checkSelfPermission(android.Manifest.permission.ACCESS_COARSE_LOCATION) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                            Host.ask(android.Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                        Nav.home()
                        Nav.goToPage = if (page == Layout.FEED_PAGE) -1 else page
                        Ui.say("Kue card added " + KueCard.where(page) + ". Hold it to move or resize it.")
                    }
                }
            }
            val list = offers
            when {
                list == null -> Working("Finding widgets")
                list.isEmpty() -> Words(if (forKey == null || feed) "No app on this phone offers a widget." else "This app has no widgets of its own.", 14, K.Soft)
                else -> list.forEach { offer ->
                    val open = openApp == offer.pkg
                    LinkRow(offer.app + " · " + offer.widgets.size, picture = {
                        val entry = Apps.all.firstOrNull { it.pkg == offer.pkg && !it.otherProfile }
                        if (entry != null) AppIcon(entry.key, 32.dp) else KueSettings.Icon(PhoneIcons.WIDGET, 24.dp, K.KueBlue)
                    }) { openApp = if (open) null else offer.pkg }
                    if (open) for (w in offer.widgets) WidgetChoice(w) { Nav.sheet = null; Host.addWidget(w, forKey) }
                }
            }
        }
    }

    @Composable
    private fun WidgetChoice(info: AppWidgetProviderInfo, onPick: () -> Unit) {
        val context = LocalContext.current
        val density = context.resources.displayMetrics.densityDpi
        val preview by produceState<ImageBitmap?>(null, info.provider) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val d = info.loadPreviewImage(context, density) ?: info.loadIcon(context, density)
                    val w = d.intrinsicWidth.coerceIn(1, 900)
                    val h = d.intrinsicHeight.coerceIn(1, 900)
                    d.toBitmap(w, h).asImageBitmap()
                }.getOrNull()
            }
        }
        val dp = context.resources.displayMetrics.density
        val cells = if (android.os.Build.VERSION.SDK_INT >= 31 && info.targetCellWidth > 0) "${info.targetCellWidth} × ${info.targetCellHeight}"
        else "${(info.minWidth / dp / 70).toInt().coerceAtLeast(1)} × ${(info.minHeight / dp / 70).toInt().coerceAtLeast(1)}"
        Column(
            Modifier.fillMaxWidth().padding(start = 18.dp).clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClick = onPick).padding(12.dp),
        ) {
            preview?.let { Image(it, null, Modifier.fillMaxWidth().heightIn(max = 160.dp), contentScale = ContentScale.Fit) }
            Spacer(Modifier.height(6.dp))
            Words(info.loadLabel(context.packageManager) + " · " + cells, 14)
        }
    }

    @Composable
    private fun PickFolder(key: String) {
        val layout = Store.layout
        val folders = FolderSort.now((layout.home + layout.dock).filterIsInstance<FolderItem>())
        val name = Apps.byKey[key]?.label ?: ""
        Frame("Put $name in a folder") {
            if (folders.size > 1) FolderSort.Chips()
            for (f in folders) {
                LinkRow(f.name + " · " + f.apps.size, picture = { FolderIcon(f, 34.dp) }) {
                    Store.update { it.addToFolder(key, f.id) }
                    Nav.sheet = null
                    Ui.say("$name is in ${f.name}")
                }
            }
            LinkRow("New folder", picture = { KueSettings.Icon(KueSettings.Icons.PLUS, 26.dp, K.Accent) }) {
                val id = Store.newId()
                Store.update { it.newFolder(key, id, "Folder") }
                Nav.sheet = Sheet.Rename(folderId = id)
            }
        }
    }

    @Composable
    private fun Rename(s: Sheet.Rename) {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val start = s.folderId?.let { Store.layout.folder(it)?.name } ?: s.key?.let { Apps.labelOf(it) } ?: ""
        var text by remember(s) { mutableStateOf(start) }
        val asks = remember { FocusRequester() }
        LaunchedEffect(s) { runCatching { asks.requestFocus() } }
        val save = {
            if (s.folderId != null) Store.update { it.renameFolder(s.folderId, text) }
            if (s.key != null) {
                // Its own name typed back in is no new name.
                Phone.rename(s.key, text.takeIf { it.trim() != Pins.label(s.key) })
                scope.launch { Apps.load(context) }
            }
            Nav.sheet = null
        }
        Frame(if (s.folderId != null) "Name the folder" else "Rename") {
            BasicTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                textStyle = TextStyle(color = K.Ink, fontSize = 17.sp, fontFamily = K.Poppins),
                cursorBrush = SolidColor(K.Accent),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(K.Raised)
                    .border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 14.dp).focusRequester(asks),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (s.key != null && Phone.renamed(s.key) != null) Button("Its own name", modifier = Modifier.weight(1f)) {
                    Phone.rename(s.key, null)
                    scope.launch { Apps.load(context) }
                    Nav.sheet = null
                }
                Button("Save", main = true, modifier = Modifier.weight(1f)) { save() }
            }
        }
    }
}
