// v2026.12.24
package art.kquinn.kuephone

import android.Manifest
import android.appwidget.AppWidgetProviderInfo
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import art.kquinn.kuephone.KueSettings.field
import art.kquinn.kuephone.KueSettings.row
import art.kquinn.kuephone.KueSettings.surface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Every pop-up in KuePhone: a sheet that rises from the bottom, with what it is about at its head (its picture, its
 * name and how it is now) and one cross, pulled down to close. A menu is laid out as Settings is, always in this order:
 * the few things done most side by side ([KueSettings.Quick]), then a list, with a switch for what is on or off, and
 * last what takes the thing away.
 */
object Sheets {
    @Composable
    fun Show() {
        val now = Nav.sheet
        var last by remember { mutableStateOf<Sheet?>(null) }
        if (now != null) last = now
        val close = { Nav.sheet = null }
        BackHandler(enabled = now != null) { close() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            KueMotion.Rise(
                now != null,
                close,
                // The dark wash behind: a tap on it closes the sheet.
                behind = { up ->
                    Box(
                        Modifier.fillMaxSize()
                            .graphicsLayer { alpha = up() }
                            .background(Color.Black.copy(alpha = if (last is Sheet.Arrange) 0f else 0.5f))
                            .then(
                                if (now == null) Modifier
                                else
                                    Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                        onClickLabel = "Close",
                                    ) {
                                        close()
                                    }
                            )
                    )
                },
            ) {
                val s = now ?: last
                // One sheet giving way to another: the card stays, and what is in it fades in (3).
                val before = remember { arrayOfNulls<Any>(1) }
                val fade = remember(s?.javaClass) { Animatable(if (before[0] == null) 1f else 0f) }
                LaunchedEffect(fade) { fade.animateTo(1f, tween(KueMotion.SWAP)) }
                SideEffect { before[0] = s?.javaClass }
                CompositionLocalProvider(LocalFade provides { fade.value }) {
                    when (s) {
                        is Sheet.AppMenu -> AppMenu(s)
                        is Sheet.FolderView -> FolderView(s.id)
                        is Sheet.FolderMenu -> FolderMenu(s.id)
                        Sheet.MostUsed -> MostUsed()
                        is Sheet.HealthWeek -> HealthSheet.Show(s.key)
                        is Sheet.CardPanels -> PanelsSheet.Show(s.open)
                        is Sheet.FolderStyle -> More.FolderStyle(s.id)
                        is Sheet.FolderPick -> More.FolderPick(s.id)
                        is Sheet.WidgetMenu -> WidgetMenu(s.widgetId)
                        is Sheet.PanelMenu -> PanelMenu(s.key)
                        Sheet.DashboardBack -> Dashboard.Ask()
                        Sheet.HomeMenu -> HomeMenu()
                        Sheet.Tidy -> Tidy()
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
                        Sheet.Screensaver -> Screensaver.Choose()
                        Sheet.Voice -> Voice.Settings()
                        Sheet.VoiceHold -> Voice.Hold()
                        Sheet.MorePages -> Pages.Ask()
                        Sheet.CallsTexts ->
                            Frame("Calls and messages", { Emblem(PhoneIcons.CALL) }) {
                                val ctx = LocalContext.current
                                Dialler.Choices()
                                KueSettings.Toggle("KuePhone's messages", "", Phone.texts, K.look) {
                                    Phone.chooseTexts(it)
                                }
                                if (Phone.texts) KueSettings.Go("Open messages", "", K.look) { Texts.open(ctx) }
                            }
                        Sheet.SpamCalls -> Frame("Spam calls", { Emblem(Spam.SHIELD) }) { Spam.Settings() }
                        Sheet.Sos -> Sos.Settings()
                        Sheet.Sim -> Sim.Show()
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
                        Sheet.SearchEngine -> Search.EngineSheet()
                        is Sheet.DiaryDay -> Week.DaySheet(s.day)
                        Sheet.WeatherPlace -> KueCard.PlaceSheet()
                        Sheet.SettingsPick -> SettingsPick()
                        Sheet.CardCalendars ->
                            Frame("Calendars", { Emblem(KueSettings.Icons.CALENDAR) }, "Shown on the dashboard") {
                                Feed.CalendarChoices(K.look)
                            }
                        is Sheet.FileApp -> More.FileApp(s.key, s.queue)
                        is Sheet.DialEdit -> Dial.Edit(s.id)
                        is Sheet.Arrange -> Arrange.Show(s.dial)
                        is Sheet.DialAll -> Dial.All(s.id)
                        is Sheet.DialRemove -> Dial.Remove(s.id, s.person, s.name)
                        is Sheet.BoxEdit -> AppsBox.Edit(s.id)
                        Sheet.DockMenu -> DockSheets.Menu()
                        Sheet.DockAdd -> DockSheets.Add()
                        is Sheet.Buttons -> Functions.Pick(s.dock)
                        is Sheet.Cover -> Covers.Choose(s.key)
                        Sheet.AiPick -> Functions.AiPick()
                        is Sheet.People -> People.Pick(s.dock)
                        is Sheet.CallWith -> Calls.With(s.always)
                        is Sheet.CallPeople -> Calls.People(s.pkg)
                        is Sheet.CallWays -> Calls.Ways(s.person, s.name, s.number)
                        is Sheet.DeletePin -> DeletePin(s.key)
                        null -> {}
                    }
                }
            }
        }
    }

    /** How far what is in the sheet has faded in, when it has just taken another's place. */
    private val LocalFade = compositionLocalOf<() -> Float> { { 1f } }

    /**
     * The sheet itself: its head, with a [picture] of what it is about and a [line] on how that is, then [content]. It
     * follows the finger down, from its head or from anywhere once it is at its top, and drops away. A [form] does so
     * only from its head, so nothing typed is lost to a scroll.
     */
    @Composable
    fun Frame(
        title: String,
        picture: (@Composable () -> Unit)? = null,
        line: String = "",
        end: (@Composable () -> Unit)? = null,
        onBounds: ((Rect) -> Unit)? = null,
        full: Boolean = false,
        scroll: ScrollState? = null,
        /**
         * When set: three dots on the right for this sheet's options, in place of the cross (it closes by a pull down).
         */
        menu: (() -> Unit)? = null,
        form: Boolean = false,
        content: @Composable () -> Unit,
    ) {
        val page = KueMotion.page({ Nav.sheet = null }, form)
        val fade = LocalFade.current
        val screen = LocalConfiguration.current.screenHeightDp
        val maxHeight = (screen * if (full) 1f else 0.85f).dp
        val shape = if (full) RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp) else RoundedCornerShape(24.dp)
        Column(
            // A box like every other, floating just clear of the edges. One the height of the screen still meets the
            // bottom edge.
            Modifier.then(
                    if (full) Modifier
                    else
                        Modifier.navigationBarsPadding()
                            .imePadding()
                            .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                )
                .fillMaxWidth()
                .heightIn(min = if (full) (screen * 0.92f).dp else 0.dp, max = maxHeight)
                .surface(K.look, shape, K.Sheet)
                // Taps inside the sheet stay in it.
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .then(if (onBounds != null) Modifier.onGloballyPositioned { onBounds(it.boundsInRoot()) } else Modifier)
                .then(if (full) Modifier.navigationBarsPadding().imePadding() else Modifier)
                // A sheet the height of the screen starts below the clock and battery, so its bar and title are clear
                // of them.
                .then(if (full) Modifier.statusBarsPadding() else Modifier)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .draggable(
                        rememberDraggableState { page?.drag(it) },
                        Orientation.Vertical,
                        onDragStopped = { page?.letGo(it) },
                    )
                    .graphicsLayer { alpha = fade() }
            ) {
                Box(Modifier.fillMaxWidth().height(KueSettings.HEAD_STRIP), contentAlignment = Alignment.Center) {
                    KueSettings.Handle(page?.stretch ?: 0f, K.look)
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 20.dp, end = 8.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (picture != null) {
                        Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) { picture() }
                        Spacer(Modifier.width(12.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Words(title, 17, K.Ink, bold = true)
                        if (line.isNotEmpty()) Words(line, 13, K.Soft)
                    }
                    if (end != null) end()
                    if (menu != null) IconButton(KueSettings.Icons.MORE, "Options", onClick = menu)
                    else KueSettings.CloseButton(K.look) { Nav.sheet = null }
                }
            }
            // [scroll]: the sheet's own, when it is moved by something else too (an app dragged to the folder's edge).
            val sheetScroll = scroll ?: rememberScrollState()
            KueSettings.Flow(
                K.look,
                Modifier.fillMaxWidth()
                    .graphicsLayer { alpha = fade() }
                    .verticalScroll(sheetScroll)
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                content = content,
            )
        }
    }

    /** A sign in place of a picture, for the head of a pop-up about something with none of its own. */
    @Composable
    internal fun Emblem(icon: String) {
        Box(
            Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(K.Raised),
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(icon, 22.dp, K.Accent)
        }
    }

    /** Whose settings: the phone's, or KuePhone's. */
    @Composable
    fun SettingsPick() {
        val context = LocalContext.current
        Frame("Settings", { Emblem(KueSettings.Icons.GEAR) }) {
            KueSettings.Go("The phone's", "", K.look, KueSettings.Icons.PHONE) {
                Nav.sheet = null
                KueCard.openPhoneSettings(context)
            }
            KueSettings.Go("KuePhone's", "", K.look, KueSettings.Icons.HUB) {
                Nav.sheet = null
                Nav.settings = true
            }
        }
    }

    /** The room a row keeps for its picture, so the words of every row start on one line. */
    @Composable
    internal fun Slot(picture: @Composable () -> Unit) =
        Box(Modifier.width(KueSettings.SIGN), contentAlignment = Alignment.CenterStart) { picture() }

    /** A row that goes somewhere: a picture or icon, words, and a chevron. */
    @Composable
    fun LinkRow(text: String, picture: @Composable () -> Unit, onClick: () -> Unit) {
        Row(
            Modifier.row(KueSettings.SIGN)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Slot(picture)
            Words(text, 15, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 14.dp, K.Soft, 2.2f)
        }
    }

    // The sheets

    @Composable
    private fun AppMenu(s: Sheet.AppMenu) {
        val context = LocalContext.current
        val entry = Apps.byKey[s.key]
        val pin = Pins.isPin(s.key)
        if (entry == null && !pin) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        val layout = Store.layout
        val onHome = layout.where(AppItem(s.key).id) != null
        val shortcuts by
            produceState(emptyList<ShortcutInfo>(), s.key) {
                value =
                    if (entry == null) emptyList() else withContext(Dispatchers.IO) { Apps.shortcuts(context, entry) }
            }
        val builtIn = remember(s.key) { entry != null && Apps.builtIn(context, entry) }
        val notes = entry?.let { Dots.notes[it.pkg] }.orEmpty()
        val locked = Phone.layoutLocked
        val folder = layout.folderOf(s.key)
        val appId = AppItem(s.key).id
        val at = whereIs(appId) ?: folder?.let { "in " + it.name }
        Frame(
            Apps.labelOf(s.key),
            { AppIcon(s.key, 40.dp) },
            (at ?: "in All apps").replaceFirstChar { it.uppercase() },
        ) {
            // The app's notifications first: tap one to open it, or clear it.
            for (n in notes) androidx.compose.runtime.key(n.key) {
                Row(
                    Modifier.row()
                        .fillMaxWidth()
                        .clickable(role = Role.Button) {
                            Nav.sheet = null
                            Nav.drawer = false
                            Dots.open(context, n)
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        // Hide notification words (Privacy Centre): only that there is one shows.
                        if (Phone.hideWords) Words("Notification · words hidden", 13, K.Soft)
                        else {
                            if (n.title.isNotEmpty()) Words(n.title, 15, bold = true)
                            if (n.text.isNotEmpty()) Words(n.text.take(160), 13, K.Soft)
                        }
                    }
                    if (n.clearable) IconButton(PhoneIcons.CLEAR, "Clear") { Dots.clear(n) }
                }
            }
            // Then the app's own shortcuts (once KuePhone is the home screen, Android hands them over).
            for (sc in shortcuts) androidx.compose.runtime.key(sc.id) {
                val icon by
                    produceState<ImageBitmap?>(null, sc.id) {
                        value = withContext(Dispatchers.IO) { Apps.shortcutIcon(context, sc, 96) }
                    }
                Row(Modifier.row(KueSettings.SIGN), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        LinkRow(
                            sc.shortLabel?.toString() ?: sc.id,
                            picture = {
                                val bmp = icon
                                if (bmp != null) Image(bmp, null, Modifier.size(32.dp))
                                else KueSettings.Icon(KueSettings.Icons.OPEN, 24.dp, K.KueBlue)
                            },
                        ) {
                            Nav.sheet = null
                            Nav.drawer = false
                            Apps.openShortcut(context, sc)
                        }
                    }
                    IconButton(PhoneIcons.PIN, "Put on the home screen") {
                        Nav.sheet = null
                        Nav.drawer = false
                        Apps.pinShortcut(context, sc)
                    }
                }
            }
            val look = K.look
            val quick = ArrayList<KueSettings.Act>()
            if (!onHome)
                quick +=
                    KueSettings.Act(PhoneIcons.HOME_ADD, "Add to home") {
                        Store.update { KueCard.addNew(it, s.key) }
                        Nav.sheet = null
                        Nav.drawer = false
                        Ui.say(Apps.labelOf(s.key) + " is " + KueCard.whereIs(s.key))
                    }
            quick += KueSettings.Act(KueSettings.Icons.EDIT, "Rename") { Nav.sheet = Sheet.Rename(key = s.key) }
            quick += KueSettings.Act(PhoneIcons.PALETTE, "Cover") { Nav.sheet = Sheet.Cover(s.key) }
            if (entry != null)
                quick +=
                    KueSettings.Act(KueSettings.Icons.INFO, "App info") {
                        Nav.sheet = null
                        Apps.details(context, entry)
                    }
            // Tick several apps and folders to move them together.
            if (onHome && !locked && !s.fromDrawer)
                quick +=
                    KueSettings.Act(KueSettings.Icons.TICK, "Select") {
                        Pick.start(appId)
                        Nav.sheet = null
                        Ui.say("Tap other apps and folders to tick them too")
                    }
            KueSettings.Quick(quick, look)
            LockRow()
            if (!locked)
                KueSettings.Go("Folder", folder?.name ?: "None", look, PhoneIcons.FOLDER) {
                    Nav.sheet = Sheet.PickFolder(s.key)
                }
            if (s.folderId != null && !locked)
                KueSettings.Do("Take out of " + (folder?.name ?: "the folder"), look, KueSettings.Icons.OPEN) {
                    Store.update { it.outOfFolder(s.key, s.folderId) }
                    Nav.sheet = null
                }
            if (onHome && !locked && !s.fromDrawer) InDashboard(appId)
            if (entry != null) {
                KueSettings.Toggle(
                    "Lock this app",
                    "",
                    s.key in Phone.locked,
                    look,
                    KueSettings.Icons.LOCK,
                ) { on ->
                    if (on) {
                        Phone.lock(s.key, true)
                        Ui.say(entry.label + " asks for your fingerprint or screen lock")
                    } else Guard.ask("Unlock " + entry.label) { Phone.lock(s.key, false) }
                }
                KueSettings.Toggle(
                    "Show its notifications",
                    "",
                    entry.pkg !in Phone.noDots,
                    look,
                    KueSettings.Icons.NOTICES,
                ) { on ->
                    Phone.chooseNoDots(entry.pkg, !on)
                }
                val shutter = layout.shutters[s.key]
                KueSettings.Toggle(
                    "Pop-up widget",
                    if (shutter == null) "" else "Swipe up on it",
                    shutter != null,
                    look,
                    PhoneIcons.WIDGET,
                ) {
                    if (shutter == null) Nav.sheet = Sheet.ShutterPicker(s.key)
                    else {
                        Widgets.delete(shutter)
                        Store.update { it.shutter(s.key, null) }
                    }
                }
                if (s.fromDrawer)
                    KueSettings.Toggle(
                        "Hide in All apps",
                        "Search still finds it",
                        s.key in Phone.hidden,
                        look,
                        PhoneIcons.HIDE,
                    ) {
                        Phone.hide(s.key, it)
                    }
            }
            // Taken away: off this place only, gone from everywhere (a website or shortcut), or off the phone.
            if (onHome && canGo(appId))
                KueSettings.Do("Remove from " + placeName(appId), look, KueSettings.Icons.CROSS) {
                    takeOff(appId, Apps.labelOf(s.key))
                }
            if (entry == null && !locked)
                KueSettings.Do("Delete", look, KueSettings.Icons.BIN, bad = true) {
                    Nav.sheet = Sheet.DeletePin(s.key)
                }
            if (entry != null && !builtIn)
                KueSettings.Do("Uninstall", look, KueSettings.Icons.BIN, bad = true) {
                    Nav.sheet = null
                    Apps.uninstall(context, entry)
                }
            if (shortcuts.isEmpty() && entry != null && !Nav.isHome)
                Words("The app's own shortcuts show here once KuePhone is your home screen.", 12, K.Soft)
        }
    }

    /** Where the icon [id] is, in words that follow a name, or null when it has no place of its own. */
    private fun whereIs(id: String): String? {
        val l = Store.layout
        return when {
            id in l.cardItems -> "in the dashboard"
            l.dock.any { it.id == id } -> "in the dock"
            l.spots[id] != null -> "on page " + (l.spots[id]!!.page + 1)
            l.where(id) != null -> "on the home screen"
            else -> null
        }
    }

    /** The place the icon [id] would be taken off, in words. */
    private fun placeName(id: String): String =
        when {
            id in Store.layout.cardItems -> "the dashboard"
            Store.layout.dock.any { it.id == id } -> "the dock"
            else -> "the home screen"
        }

    /** Whether the icon [id] is among the dashboard's apps, where the dashboard has them. */
    @Composable
    private fun InDashboard(id: String) {
        if (!Phone.cardApps || Store.layout.widgets.none { it.widgetId == KueCard.ID }) return
        KueSettings.Toggle("In the dashboard", "", id in Store.layout.cardItems, K.look, KueSettings.Icons.KUE) { on ->
            Store.update { if (on) it.intoCard(id) else it.outOfCard(id) }
        }
    }

    /**
     * In the menu of something held while the layout is locked: the lock itself, to let it go right there. Once it is
     * off, the rest of the menu comes in under it.
     */
    @Composable
    private fun LockRow() {
        val was = remember { Phone.layoutLocked }
        if (was)
            KueSettings.Toggle("Lock the layout", "", Phone.layoutLocked, K.look, KueSettings.Icons.LOCK) {
                Phone.chooseLayoutLocked(it)
            }
    }

    /** Whether the icon [id] can be taken away: with the layout locked, only out of the dock. */
    private fun canGo(id: String): Boolean = !Phone.layoutLocked || Store.layout.dock.any { it.id == id }

    /**
     * Takes the icon [id], an app's or a folder's, off its page or out of the dock. It can be undone for a while; its
     * apps are still in All apps.
     */
    private fun takeOff(id: String, name: String) {
        val was = Store.layout
        Store.update { it.remove(id) }
        Nav.sheet = null
        KueCard.offerUndo("$name removed", was, clearOfDock = was.dock.any { it.id == id })
    }

    /** Asked before a website or shortcut is deleted from everywhere. */
    @Composable
    private fun DeletePin(key: String) {
        val context = LocalContext.current
        val name = Apps.labelOf(key)
        Frame("Delete $name?", { AppIcon(key, 40.dp) }) {
            Words(
                "$name comes off every page, folder and box. You can put it back later from its app or the website.",
                13,
                K.Soft,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button("Delete", main = true, icon = KueSettings.Icons.BIN) {
                    Store.update { l ->
                        l.prune(l.keys() - key).copy(boxes = l.boxes.mapValues { (_, v) -> v - ("a:" + key) })
                    }
                    Pins.forget(context, key)
                    Nav.sheet = null
                    Ui.say("$name deleted")
                }
                Button("Cancel") { Nav.sheet = null }
            }
        }
    }

    @Composable
    private fun FolderView(id: String) {
        val folder = Store.layout.folder(id)
        if (folder == null) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        // One fewer across than the home screen, with room between.
        val across = (minOf(Phone.columns, 5) - 1).coerceIn(3, 4)
        // An app held near the top or bottom of the open folder moves the folder up or down under it, faster the nearer
        // the edge, so it can be put anywhere in a long folder.
        val scroll = rememberScrollState()
        val edge = with(LocalDensity.current) { 110.dp.toPx() }
        LaunchedEffect(id) {
            while (true) {
                withFrameNanos {}
                val d = Drags.now ?: continue
                if (d.folderId != id) continue
                val area = Drags.folderArea
                val y = d.at.y
                if (y < area.top - edge || y > area.bottom + edge) continue
                val step =
                    when {
                        y < area.top + edge -> -((area.top + edge - y) / edge).coerceIn(0.15f, 1f) * 28f
                        y > area.bottom - edge -> ((y - (area.bottom - edge)) / edge).coerceIn(0.15f, 1f) * 28f
                        else -> 0f
                    }
                if (step != 0f) scroll.scrollBy(step)
            }
        }
        // Just the name, with three dots on the right for the folder's options; it closes by a pull down.
        Frame(
            folder.name,
            onBounds = { Drags.folderArea = it },
            full = Phone.folderFull,
            scroll = scroll,
            menu = { Nav.sheet = Sheet.FolderMenu(id) },
        ) {
            @Composable
            fun grid(apps: List<String>) {
                // Room above the first row for the count badges, which sit up off the icons' corners.
                Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    for (row in apps.chunked(across)) {
                        Row(Modifier.fillMaxWidth()) {
                            for (k in row) androidx.compose.runtime.key(k) {
                                Home.Cell(
                                    AppItem(k),
                                    null,
                                    0,
                                    labels = true,
                                    modifier = Modifier.weight(1f),
                                    inFolder = id,
                                    onOpened = { Nav.sheet = null },
                                )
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
                val pager = rememberPagerState { chunks.size }
                HorizontalPager(state = pager, modifier = Modifier.fillMaxWidth()) { p ->
                    grid(chunks[p])
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    for (i in chunks.indices) Box(
                        Modifier.padding(horizontal = 4.dp)
                            .size(if (i == pager.currentPage) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(K.Ink.copy(alpha = if (i == pager.currentPage) 0.95f else 0.4f))
                    )
                }
            } else grid(folder.apps)
            if (!Phone.layoutLocked)
                Words("Hold and drag an app to move it. Drop it outside to put it on the home screen too.", 12, K.Soft)
            Button("Choose its apps", icon = KueSettings.Icons.PLUS) { Nav.sheet = Sheet.FolderPick(id) }
        }
    }

    /**
     * The "Most used" folder opened: the apps opened most, four across. KuePhone fills it, so nothing is dragged in or
     * out; hold an app for its menu.
     */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    private fun MostUsed() {
        val context = LocalContext.current
        // As it stood when opened, so nothing moves under the finger.
        val apps = remember { Phone.mostUsed(KueCard.MOST_USED) }
        Frame("Most used", full = Phone.folderFull) {
            if (apps.isEmpty()) Words("Fills itself as you open apps.", 13, K.Soft)
            Column(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                for (row in apps.chunked(4)) Row(Modifier.fillMaxWidth()) {
                    for (k in row) Column(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .combinedClickable(
                                onClickLabel = "Open",
                                onLongClickLabel = "Menu",
                                onLongClick = { Nav.sheet = Sheet.AppMenu(k, null, true) },
                                onClick = {
                                    Nav.sheet = null
                                    Apps.open(context, k)
                                },
                            )
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        val count = if (Phone.dots) Home.countFor(k) else 0
                        // Room round the icon for its count, which stands off the corner.
                        Box(Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp)) {
                            AppIcon(k, Phone.iconDp.dp)
                            if (count > 0)
                                Home.Badge(count, Modifier.align(Alignment.TopEnd).offset(x = 10.dp, y = (-8).dp))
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
        if (folder == null) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        val locked = Phone.layoutLocked
        val look = K.look
        val many = folder.apps.size.toString() + (if (folder.apps.size == 1) " app" else " apps")
        Frame(folder.name, { FolderIcon(folder, 40.dp) }, listOfNotNull(many, whereIs(id)).joinToString(", ")) {
            LockRow()
            KueSettings.Go("Choose its apps", folder.apps.size.toString(), look, KueSettings.Icons.PLUS) {
                Nav.sheet = Sheet.FolderPick(id)
            }
            KueSettings.Go("Look and feel", "", look, PhoneIcons.PALETTE) { Nav.sheet = Sheet.FolderStyle(id) }
            // Misc only: go through its apps one at a time, choosing each one's folder.
            if (!locked && folder.name.trim().equals(Categories.MISC, true) && folder.apps.isNotEmpty())
                KueSettings.Go("Sort each app", "", look, PhoneIcons.SORT_FOLDERS) {
                    Nav.sheet = Sheet.FileApp(folder.apps[0], folder.apps.drop(1))
                }
            if (!locked) InDashboard(id)
            if (canGo(id))
                KueSettings.Do("Remove from " + placeName(id), look, KueSettings.Icons.CROSS) {
                    takeOff(id, folder.name)
                }
        }
    }

    @Composable
    private fun WidgetMenu(widgetId: Int) {
        val context = LocalContext.current
        val info = remember(widgetId) { Widgets.info(widgetId) }
        val card = widgetId == KueCard.ID
        val name =
            if (card) "Dashboard"
            else
                info?.loadLabel(context.packageManager)
                    ?: Store.layout.panelWidgets[widgetId]?.let { Panels.name(it) }
                    ?: "Widget"
        val slot = Store.layout.widgets.firstOrNull { it.widgetId == widgetId }
        val look = K.look
        val kind = Store.layout.panelWidgets[widgetId]
        val sign = if (card) KueSettings.Icons.KUE else kind?.let { Panels.sign(it) } ?: PhoneIcons.WIDGET
        Frame(name, { Emblem(sign) }) {
            val locked = Phone.layoutLocked
            val docked = slot?.page == Layout.DOCK_PAGE
            if (card) {
                val quick = ArrayList<KueSettings.Act>()
                if (!locked) quick += KueSettings.Act(PhoneIcons.WIDGET, "Panels") { Nav.sheet = Sheet.CardPanels() }
                if (!locked && Store.layout.canSplit())
                    quick +=
                        KueSettings.Act(PhoneIcons.HALF, "Split up") {
                            Nav.sheet = null
                            KueCard.splitAll()
                        }
                quick += KueSettings.Act(KueSettings.Icons.CALENDAR, "Calendars") { Nav.sheet = Sheet.CardCalendars }
                quick += KueSettings.Act(Panels.sign(Panels.WEATHER), "Weather") { Nav.sheet = Sheet.WeatherPlace }
                KueSettings.Quick(quick, look)
            }
            LockRow()
            if (kind == Panels.DIAL)
                KueSettings.Go("People", Store.layout.dialFor(widgetId).size.toString(), look, PhoneIcons.CONTACT) {
                    Nav.sheet = Sheet.DialEdit(widgetId)
                }
            if (kind == Panels.APPS)
                KueSettings.Go("Choose what is in it", "", look, PhoneIcons.APPS) {
                    Nav.sheet = Sheet.BoxEdit(widgetId)
                }
            Functions.behind(kind)?.let { b ->
                KueSettings.Go(b.name, b.now, look, b.icon) { Nav.sheet = b.sheet }
            }
            // How it looks can be changed with the layout locked: nothing moves.
            if (kind != null && kind != Panels.TOOLS)
                KueSettings.Go("Style", "", look, PhoneIcons.PALETTE) {
                    Nav.sheet = null
                    Nav.resizing = widgetId
                    Styles.open = widgetId
                }
            if (slot != null && !locked) Where(slot)
            // The dock can be full of these, with no empty place to hold.
            if (docked)
                KueSettings.Go("Add more to the dock", "", look, KueSettings.Icons.PLUS) { Nav.sheet = Sheet.DockMenu }
            // A panel can fill its page, with no empty place to hold.
            if (slot != null && slot.page >= 0 && Store.layout.pageCount > 1 && !locked)
                KueSettings.Do("Remove this page", look, KueSettings.Icons.DOCUMENT) { Pages.ask(slot.page) }
            if (!locked || docked)
                KueSettings.Do(
                    if (docked) "Remove from the dock" else if (card) "Remove the whole dashboard" else "Remove",
                    look,
                    KueSettings.Icons.CROSS,
                ) {
                    takeOff(widgetId, name)
                }
        }
    }

    /** Takes widget or panel [id] away. It can be undone for a while; only then is it gone. */
    internal fun takeOff(id: Int, name: String) {
        val was = Store.layout
        Store.update { it.takeOff(id) }
        Nav.sheet = null
        KueCard.offerUndo(
            "$name removed",
            was,
            done = {
                if (id > 0) Widgets.delete(id)
                if (id == KueCard.ID && Dashboard.gone) Ui.say("Hold an empty space to put the dashboard back.")
            },
            clearOfDock = was.widgets.any { it.widgetId == id && it.page == Layout.DOCK_PAGE },
        )
    }

    /** One panel of the dashboard, held there. What is done here is done to that one; the dashboard is a tap away. */
    @Composable
    private fun PanelMenu(key: String) {
        if (key !in Store.layout.panels || !Store.layout.hasCard()) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        val look = K.look
        val locked = Phone.layoutLocked
        Frame(Panels.name(key), { Emblem(Panels.sign(key)) }, "In the dashboard") {
            LockRow()
            when (key) {
                Panels.WEATHER ->
                    KueSettings.Go(
                        "Weather for",
                        Phone.weatherPlace.substringBefore('|').ifEmpty { "Where I am" },
                        look,
                        KueSettings.Icons.WEB,
                    ) {
                        Nav.sheet = Sheet.WeatherPlace
                    }
                Panels.DIARY ->
                    KueSettings.Go("Calendars", "", look, KueSettings.Icons.CALENDAR) {
                        Nav.sheet = Sheet.CardCalendars
                    }
                Panels.DIAL ->
                    KueSettings.Go("People", Store.layout.dial.size.toString(), look, PhoneIcons.CONTACT) {
                        Nav.sheet = Sheet.DialEdit(0)
                    }
            }
            KueSettings.Go("Size and settings", "", look, KueSettings.Icons.GEAR) {
                Nav.sheet = Sheet.CardPanels(key)
            }
            if (!locked)
                KueSettings.Do("Take it out of the dashboard", look, KueSettings.Icons.OPEN) {
                    Nav.sheet = null
                    KueCard.takeOut(key)
                }
            KueSettings.Go("The whole dashboard", "", look, KueSettings.Icons.KUE) {
                Nav.sheet = Sheet.WidgetMenu(KueCard.ID)
            }
            if (!locked)
                KueSettings.Do("Remove " + Panels.name(key), look, KueSettings.Icons.CROSS) {
                    KueCard.removePanel(key)
                }
        }
    }

    /** Where a widget or panel is: the feed, any page, a new one, or the dock. Another picked, it goes there. */
    @Composable
    private fun Where(slot: WidgetSlot) {
        val id = slot.widgetId
        val pages = Store.layout.pageCount.coerceAtLeast(1)
        fun toPage(to: Int) {
            val go = {
                if (to >= pages) Store.update { it.newPage() }
                val g = Store.grid
                if (g != null) Store.update { it.placeWidgetAt(id, Spot(to, 0, 0), g) }
                else Store.update { it.placeWidget(id, to, null) }
                Nav.goToPage = to
                Nav.sheet = null
            }
            if (to >= pages) Pages.more("Add another page?", go) else go()
        }
        val places = ArrayList<Triple<Int, String, () -> Unit>>()
        if (Phone.feedShown || slot.page == Layout.FEED_PAGE)
            places +=
                Triple(Layout.FEED_PAGE, "The feed") {
                    Store.update { it.widgetPage(id, Layout.FEED_PAGE) }
                    Nav.goToPage = -1
                    Nav.sheet = null
                }
        for (p in 0 until pages) places += Triple(p, "Page " + (p + 1)) { toPage(p) }
        places += Triple(pages, "A new page") { toPage(pages) }
        places +=
            Triple(Layout.DOCK_PAGE, "The dock") {
                Store.update { it.intoDock(id) }
                Nav.sheet = null
            }
        val at = places.indexOfFirst { it.first == slot.page }
        KueSettings.Choices("Where it is", places.map { it.second }, at, K.look, PhoneIcons.PIN) { n ->
            if (n != at) places[n].third()
        }
    }

    @Composable
    private fun HomeMenu() {
        val look = K.look
        val pages = Store.layout.pageCount.coerceAtLeast(1)
        val at = if (Nav.onFeed) "The feed" else if (pages > 1) "Page " + (Nav.page + 1) + " of " + pages else ""
        Frame("Home screen", { Emblem(KueSettings.Icons.HUB) }, at) {
            KueSettings.Quick(
                listOf(
                    KueSettings.Act(KueSettings.Icons.PLUS, "Add") { Nav.sheet = Sheet.AddPanel },
                    KueSettings.Act(PhoneIcons.WIDGET, "Widgets") { Nav.sheet = Sheet.WidgetPicker },
                    // Wallpaper, themes and icons are all in Settings › Look and feel: one place, one name.
                    KueSettings.Act(PhoneIcons.PALETTE, "Look") {
                        Nav.sheet = null
                        Nav.settingsAt = "look"
                        Nav.settings = true
                    },
                    KueSettings.Act(KueSettings.Icons.GEAR, "Settings") {
                        Nav.sheet = null
                        Nav.settings = true
                    },
                ),
                look,
            )
            val locked = Phone.layoutLocked
            if (Dashboard.gone) KueSettings.Do(Dashboard.putsBack, look, PhoneIcons.UNDO) { Dashboard.putBack() }
            KueSettings.Toggle("Lock the layout", "", locked, look, KueSettings.Icons.LOCK) {
                Phone.chooseLayoutLocked(it)
            }
            if (!locked) {
                val g = Store.grid
                KueSettings.Go(
                    "Rows and sizes",
                    if (g == null) "" else g.cols.toString() + " by " + g.rows,
                    look,
                    PhoneIcons.RESIZE,
                ) {
                    Nav.sheet = Sheet.Arrange()
                }
                KueSettings.Go("Gap between boxes", Phone.gapUnderDp.toString(), look, PhoneIcons.GAP) { Gaps.open() }
            }
            KueSettings.Go("Add a page", "", look, PhoneIcons.PAGE_ADD) { Pages.add() }
            if (!locked) {
                if (pages > 1 && !Nav.onFeed)
                    KueSettings.Do("Remove this page", look, KueSettings.Icons.BIN) { Pages.ask(Nav.page) }
                Pages.putBackNumber?.let { n ->
                    KueSettings.Do("Put back page $n", look, PhoneIcons.UNDO) { Pages.putBack() }
                }
                KueSettings.Go("Tidy up", "", look, PhoneIcons.SORT_FOLDERS) { Nav.sheet = Sheet.Tidy }
            }
            // Left of the home screen. Never there on the Simple one.
            if (!SimpleLayout.on)
                KueSettings.Toggle("The feed", "", Phone.feedOn, look, KueSettings.Icons.VIEW_PICTURES) {
                    Phone.chooseFeedOn(it)
                }
        }
    }

    /** The home screen's sorting, a tap in from its menu. */
    @Composable
    private fun Tidy() {
        val look = K.look
        Frame("Tidy up", { Emblem(PhoneIcons.SORT_FOLDERS) }) {
            KueSettings.Go("Sort into folders", "", look, PhoneIcons.FOLDER) { Nav.sheet = Sheet.SortAsk }
            // Every app and folder, in its order on the screens, moves up into the free places from the first page
            // on; widgets stay where they are; empty pages go.
            KueSettings.Do("Close the gaps", look, KueSettings.Icons.SORT) {
                Nav.sheet = null
                val g = Store.grid
                if (g != null) {
                    Phone.keepBeforeSort(Store.layout.toJson())
                    Store.update { it.packUp(g).copy(dock = it.dock.filter { d -> d !is Gap }) }
                    Report.note("closed up the gaps")
                    Ui.say("Gaps closed up. Tidy up › Undo sort puts them back.")
                }
            }
            if (Phone.beforeSort() != null)
                KueSettings.Do("Undo sort", look, PhoneIcons.UNDO) {
                    Layout.fromJson(Phone.beforeSort())?.let { old ->
                        if (Phone.beforeBackup()) Store.swap(old.withWidgetsOf(Store.layout))
                        else
                            Store.update { now ->
                                old.copy(
                                    widgets = now.widgets,
                                    shutters = now.shutters,
                                    panelWidgets = now.panelWidgets,
                                )
                            }
                    }
                    Phone.keepBeforeSort(null)
                    Host.clearGone()
                    Nav.sheet = null
                    Ui.say("Home screen put back as it was before the sort")
                }
        }
    }

    /** Every widget on the phone, by app: tap an app to see its widgets, tap a widget to put it on. */
    @Composable
    private fun WidgetPicker(forKey: String?) {
        val context = LocalContext.current
        val pkg = forKey?.let { Apps.byKey[it]?.pkg }
        val offers by
            produceState<List<Widgets.Offer>?>(null, pkg) {
                value =
                    withContext(Dispatchers.IO) { Widgets.offers(context) }
                        .let { all -> if (pkg == null) all else all.filter { it.pkg == pkg } }
            }
        var openApp by remember { mutableStateOf(pkg) }
        val feed = forKey == Feed.KEY
        Frame(
            if (forKey == null) "Add a widget"
            else if (feed) "Add a widget to the feed" else Apps.labelOf(forKey) + " pop-up widget",
            { if (forKey == null || feed) Emblem(PhoneIcons.WIDGET) else AppIcon(forKey, 40.dp) },
            if (forKey == null || feed) "" else "Swipe up on its icon and this pops up.",
        ) {
            // What is on the screens now, each with where it is: tap to be taken there, or take it off.
            if (forKey == null || feed) {
                val placed = Store.layout.widgets
                if (placed.isNotEmpty()) {
                    KueSettings.GroupLabel("On your screens", K.look)
                    for (w in placed) {
                        val wname = KueCard.widgetName(w.widgetId, context)
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 56.dp)
                                .clickable(role = Role.Button, onClickLabel = "Show") {
                                    Nav.home()
                                    Nav.goToPage =
                                        if (w.page == Layout.FEED_PAGE) -1
                                        else if (w.page == Layout.DOCK_PAGE) null else w.page
                                    Ui.say(wname + " is " + KueCard.where(w.page))
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Words(wname, 15)
                                Words(
                                    KueCard.where(w.page).replaceFirstChar { it.uppercase() } +
                                        " · " +
                                        w.heightDp +
                                        " high",
                                    12,
                                    K.Soft,
                                )
                            }
                            IconButton(KueSettings.Icons.BIN, "Take $wname off") {
                                takeOff(w.widgetId, KueCard.titleOf(w.widgetId, context))
                                Report.note(
                                    "widget taken off from the list: " +
                                        (if (w.widgetId < 0) wname else "#" + w.widgetId) +
                                        " " +
                                        KueCard.where(w.page) +
                                        " " +
                                        w.heightDp +
                                        " dp"
                                )
                            }
                        }
                    }
                    KueSettings.GroupLabel("Add a widget", K.look, Modifier.padding(top = 8.dp))
                }
            }
            // KuePhone's own card first: time, weather, calendar and steps.
            if (forKey == null || feed) {
                val have = Store.layout.widgets.firstOrNull { it.widgetId == KueCard.ID }
                LinkRow(
                    if (have != null) "Dashboard · show me where it is"
                    else if (Dashboard.gone) "Dashboard · put it back as it was"
                    else "Dashboard · time, weather, calendar, steps",
                    picture = { KueSettings.Icon(KueSettings.Icons.KUE, 22.dp, K.Accent) },
                ) {
                    if (have == null && Dashboard.gone) {
                        Dashboard.putBack()
                        return@LinkRow
                    }
                    // It is taken to and shown; somewhere it can't be seen (the feed switched off, or its widgets
                    // hidden) it comes home.
                    val hidden =
                        have != null &&
                            have.page == Layout.FEED_PAGE &&
                            (!Phone.feedShown || "widgets" in Phone.feedHidden)
                    if (have != null && !hidden) {
                        Nav.home()
                        Nav.goToPage =
                            if (have.page == Layout.FEED_PAGE) -1
                            else if (have.page == Layout.DOCK_PAGE) null else have.page
                        Ui.say("The dashboard is " + KueCard.where(have.page) + ". Hold it to move it.")
                    } else {
                        if (hidden) Store.update { it.removeWidget(KueCard.ID) }
                        // On the page showing where there is room for it; if not, the next page with room, or a new
                        // one, so nothing is squeezed.
                        val first =
                            if (feed && Phone.feedShown && "widgets" !in Phone.feedHidden) Layout.FEED_PAGE
                            else Nav.page
                        Store.update { it.withCard(first) }
                        val page = Store.layout.widgets.firstOrNull { it.widgetId == KueCard.ID }?.page ?: first
                        Report.note("Dashboard on page " + page)
                        if (
                            Phone.weatherPlace.isEmpty() &&
                                context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) !=
                                    PackageManager.PERMISSION_GRANTED
                        ) {
                            Host.ask(Manifest.permission.ACCESS_COARSE_LOCATION)
                        }
                        Nav.home()
                        Nav.goToPage = if (page == Layout.FEED_PAGE) -1 else page
                        Ui.say("Dashboard added " + KueCard.where(page) + ". Hold it to move or resize it.")
                    }
                }
            }
            val list = offers
            when {
                list == null -> Working("Finding widgets")
                list.isEmpty() ->
                    Words(
                        if (forKey == null || feed) "No app on this phone offers a widget."
                        else "This app has no widgets of its own.",
                        13,
                        K.Soft,
                    )
                else ->
                    list.forEach { offer ->
                        val open = openApp == offer.pkg
                        LinkRow(
                            offer.app + " · " + offer.widgets.size,
                            picture = {
                                val entry = Apps.all.firstOrNull { it.pkg == offer.pkg && !it.otherProfile }
                                if (entry != null) AppIcon(entry.key, 32.dp)
                                else KueSettings.Icon(PhoneIcons.WIDGET, 24.dp, K.KueBlue)
                            },
                        ) {
                            openApp = if (open) null else offer.pkg
                        }
                        if (open)
                            for (w in offer.widgets) WidgetChoice(w) {
                                Nav.sheet = null
                                Host.addWidget(w, forKey)
                            }
                    }
            }
        }
    }

    @Composable
    private fun WidgetChoice(info: AppWidgetProviderInfo, onPick: () -> Unit) {
        val context = LocalContext.current
        val density = context.resources.displayMetrics.densityDpi
        val preview by
            produceState<ImageBitmap?>(null, info.provider) {
                value =
                    withContext(Dispatchers.IO) {
                        runCatching {
                            val d = info.loadPreviewImage(context, density) ?: info.loadIcon(context, density)
                            val w = d.intrinsicWidth.coerceIn(1, 900)
                            val h = d.intrinsicHeight.coerceIn(1, 900)
                            d.toBitmap(w, h).asImageBitmap()
                        }
                            .getOrNull()
                    }
            }
        val dp = context.resources.displayMetrics.density
        val cells =
            if (Build.VERSION.SDK_INT >= 31 && info.targetCellWidth > 0)
                "${info.targetCellWidth} × ${info.targetCellHeight}"
            else
                "${(info.minWidth / dp / 70).toInt().coerceAtLeast(1)} × ${(info.minHeight / dp / 70).toInt().coerceAtLeast(1)}"
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onPick)
                .padding(start = 44.dp, top = 8.dp, bottom = 12.dp)
        ) {
            preview?.let {
                Image(it, null, Modifier.fillMaxWidth().heightIn(max = 160.dp), contentScale = ContentScale.Fit)
            }
            Spacer(Modifier.height(6.dp))
            Words(info.loadLabel(context.packageManager) + " · " + cells, 15)
        }
    }

    @Composable
    private fun PickFolder(key: String) {
        val layout = Store.layout
        val folders = FolderSort.now((layout.home + layout.dock).filterIsInstance<FolderItem>())
        val name = Apps.byKey[key]?.label ?: ""
        Frame("Put $name in a folder", { Emblem(PhoneIcons.FOLDER) }) {
            if (folders.size > 1) FolderSort.Chips()
            for (f in folders) {
                LinkRow(f.name + " · " + f.apps.size, picture = { FolderIcon(f, 32.dp) }) {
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
        Frame(
            if (s.folderId != null) "Name the folder" else "Rename",
            { Emblem(KueSettings.Icons.EDIT) },
            form = true,
        ) {
            Box(Modifier.field(K.look), contentAlignment = Alignment.CenterStart) {
                Typed(text, "Name", 17, Modifier.focusRequester(asks), onDone = save) { text = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button("Save", main = true) { save() }
                if (s.key != null && Phone.renamed(s.key) != null)
                    Button("Its own name") {
                        Phone.rename(s.key, null)
                        scope.launch { Apps.load(context) }
                        Nav.sheet = null
                    }
            }
        }
    }
}
