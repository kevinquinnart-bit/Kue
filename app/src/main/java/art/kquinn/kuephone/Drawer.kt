// v2026.12.25
package art.kquinn.kuephone

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephone.KueSettings.surface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * All apps: rises from the bottom over the home screen. A search box at the top that also finds contacts (Call, Text)
 * and answers sums; the keyboard's Go opens the first match. The most used apps in a row, then every app A to Z under
 * its letter with a letter bar to jump, or grouped into the same kinds as the folders. Pull down at the top to close.
 * Hold an app for its menu, or hold and drag it out onto the home screen.
 */
object Drawer {
    /** Opened by a swipe down set to search: the keyboard comes up at once. */
    var searchFirst by mutableStateOf(false)
    /** Opened from the Kue card's Search: the web and AI apps come first, and Go searches the web. */
    var webFirst by mutableStateOf(false)

    private sealed class Entry {
        data class Letter(val letter: String) : Entry()

        data class App(val entry: AppEntry) : Entry()
    }

    @Composable
    fun Panel() {
        val open = Nav.drawer
        val draggingOut = Drags.now?.fromDrawer == true
        // An app dragged out: All apps steps aside so the home screen shows where it will land, and doesn't come back.
        val out = remember { booleanArrayOf(false) }
        if (draggingOut) out[0] = true else if (open) out[0] = false
        val aside = out[0]
        KueMotion.Rise(open || draggingOut, { Nav.drawer = false }, Modifier.fillMaxSize(), still = aside) {
            Page(open, draggingOut, aside)
        }
    }

    @Composable
    private fun Page(open: Boolean, draggingOut: Boolean, aside: Boolean) {
        val context = LocalContext.current
        val focus = LocalFocusManager.current
        val keyboard = LocalSoftwareKeyboardController.current
        val scope = rememberCoroutineScope()
        var query by rememberSaveable { mutableStateOf("") }
        val asks = remember { FocusRequester() }
        val close = {
            focus.clearFocus()
            keyboard?.hide()
            query = ""
            Nav.drawer = false
        }
        // The keyboard goes, so it doesn't cover where the app is to be dropped.
        LaunchedEffect(draggingOut) {
            if (draggingOut) {
                keyboard?.hide()
                focus.clearFocus()
            }
        }
        LaunchedEffect(open) {
            if (open && (Phone.keyboardFirst || searchFirst)) runCatching { asks.requestFocus() }
            if (!open) {
                query = ""
                searchFirst = false
                webFirst = false
                keyboard?.hide()
                focus.clearFocus()
            }
        }
        Box(
            Modifier.fillMaxSize()
                .graphicsLayer { alpha = if (aside) 0f else 1f }
                .background(K.Page.copy(alpha = maxOf(Phone.panelAlpha, 0.9f)))
        ) {
            val all = Apps.all
            val typed = query.trim()
            val visible = remember(all, Phone.hidden) { all.filter { it.key !in Phone.hidden } }
            val results =
                remember(all, typed) { if (typed.isEmpty()) emptyList() else Alphabet.search(all, typed) { it.label } }
            // Folders by their names, each with where it is.
            val folders =
                remember(Store.layout, typed) {
                    if (typed.length < 2) emptyList()
                    else
                        Alphabet.search(
                            (Store.layout.dock + Store.layout.home).filterIsInstance<FolderItem>(),
                            typed,
                        ) {
                            it.name
                        }
                }
            val mode = Phone.drawerMode
            val groups =
                remember(visible, mode) {
                    if (mode == 1) {
                        val byKind = visible.groupBy {
                            Categories.folderOf(
                                Categories.Facts(it.key, it.label, it.pkg, it.declared, it.game, it.browser, it.roles)
                            )
                        }
                        Categories.ORDER.mapNotNull { k -> byKind[k]?.let { k to it } }
                    } else Alphabet.group(visible) { it.label }
                }
            // The most used apps, as a row at the top.
            val frequent =
                remember(visible, Phone.frequentRow, open) {
                    if (!Phone.frequentRow) emptyList()
                    else
                        visible
                            .filter { Phone.usesOf(it.key) > 0 }
                            .sortedByDescending { Phone.usesOf(it.key) }
                            .take(columns())
                }
            val sum = remember(typed) { Calc.answer(typed) ?: Units.convert(typed) }
            // Action Search: something to do, and the phone's settings pages.
            val act = remember(typed) { Ask.parse(typed) }
            val settingsFound = remember(typed) { Ask.settings(typed) }
            // Every app's shortcuts (read once each time All apps opens), and calendar events, found by their names.
            val allShortcuts =
                produceState(emptyList<Pair<AppEntry, ShortcutInfo>>(), open) {
                        if (open)
                            value =
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                            all.filter { it.key !in Phone.hidden }
                                                .flatMap { e -> Apps.shortcuts(context, e).map { e to it } }
                                        }
                                        .getOrDefault(emptyList())
                                }
                    }
                    .value
            val shortcutsFound =
                remember(typed, allShortcuts) {
                    if (typed.length < 2) emptyList()
                    else
                        allShortcuts
                            .filter { (_, sc) ->
                                Alphabet.matches(sc.shortLabel?.toString() ?: "", typed) ||
                                    Alphabet.matches(sc.longLabel?.toString() ?: "", typed)
                            }
                            .take(4)
                }
            val eventsFound =
                produceState(emptyList<Feed.Found>(), typed) {
                        value =
                            if (typed.length < 3) emptyList()
                            else {
                                delay(250)
                                withContext(Dispatchers.IO) {
                                    Feed.findEvents(context, typed)
                                }
                            }
                    }
                    .value
            // New on the phone in the last week, newest first.
            val fresh =
                remember(visible, open) {
                    val week = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
                    visible.filter { it.installedAt > week }.sortedByDescending { it.installedAt }.take(columns())
                }
            // Speaking instead of typing.
            val voice =
                rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
                    r.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
                        query = it
                    }
                }
            val people =
                produceState(emptyList<Contacts.Person>(), typed, Phone.contactsSearch) {
                        value =
                            if (!Phone.contactsSearch || typed.length < 2) emptyList()
                            else
                                withContext(Dispatchers.IO) {
                                    Contacts.search(context, typed)
                                }
                    }
                    .value
            // Web suggestions as you type, a moment after the typing stops.
            val suggested =
                produceState(emptyList<String>(), typed, Phone.suggestions) {
                        value =
                            if (!Phone.suggestions || typed.length < 2 || sum != null) emptyList()
                            else {
                                delay(300)
                                withContext(Dispatchers.IO) {
                                    Search.suggest(typed)
                                }
                            }
                    }
                    .value
            val list = Phone.drawerLayout == 1
            val iconDp = Phone.drawerIconDp
            val rows =
                remember(groups) {
                    groups.flatMap { (l, list) -> listOf<Entry>(Entry.Letter(l)) + list.map { Entry.App(it) } }
                }
            val letterAt =
                remember(rows) {
                    rows
                        .withIndex()
                        .filter { it.value is Entry.Letter }
                        .associate { (it.value as Entry.Letter).letter to it.index }
                }
            val grid = rememberLazyGridState()
            LaunchedEffect(typed) { grid.scrollToItem(0) }
            // The keyboard leaves the screen where it is; the list stops above it.
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Box(
                    Modifier.fillMaxWidth().height(KueSettings.HEAD_STRIP).clickable(onClickLabel = "Back") { close() },
                    contentAlignment = Alignment.Center,
                ) {
                    KueSettings.Handle(KueMotion.LocalPage.current?.stretch ?: 0f, K.look)
                }
                // The search box the full width; the order and Settings on a line of their own under it.
                Column(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 2.dp)) {
                    Row(
                        Modifier.fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .surface(K.look, RoundedCornerShape(50))
                            .padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty())
                                Words(
                                    if (webFirst) "Search the web or ask AI" else "Search " + visible.size + " apps",
                                    15,
                                    K.Soft,
                                )
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                                cursorBrush = SolidColor(K.Accent),
                                keyboardOptions =
                                    KeyboardOptions(
                                        capitalization = KeyboardCapitalization.None,
                                        imeAction = ImeAction.Go,
                                    ),
                                keyboardActions =
                                    KeyboardActions(
                                        onGo = {
                                            val first = results.firstOrNull()
                                            if (webFirst) {
                                                if (typed.isNotEmpty()) Search.web(context, typed)
                                            } else if (first != null) Apps.open(context, first.key)
                                            else if (typed.isNotEmpty()) Search.web(context, typed)
                                            close()
                                        }
                                    ),
                                modifier = Modifier.fillMaxWidth().focusRequester(asks),
                            )
                        }
                        // The chosen search engine's own page in one tap; a hold chooses another.
                        val engine = Search.ENGINES[Phone.searchEngine].first
                        if (query.isEmpty())
                            Box(
                                Modifier.size(40.dp).clip(RoundedCornerShape(50)).combinedClickable(
                                    role = Role.Button,
                                    onClickLabel = "Open $engine",
                                    onLongClickLabel = "Choose the search engine",
                                    onLongClick = { Nav.sheet = Sheet.SearchEngine },
                                ) {
                                    Search.openEngine(context)
                                    close()
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                Words(engine.take(1), 20, K.Accent, bold = true)
                            }
                        if (query.isNotEmpty()) {
                            KueSettings.Clear(K.look) { query = "" }
                        } else {
                            Box(
                                Modifier.size(40.dp).clip(RoundedCornerShape(50)).clickable(
                                    role = Role.Button,
                                    onClickLabel = "Speak",
                                ) {
                                    val ask =
                                        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                            .putExtra(
                                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                                            )
                                            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-GB")
                                    runCatching { voice.launch(ask) }
                                        .onFailure { Ui.say("This phone has no voice typing") }
                                },
                                contentAlignment = Alignment.Center,
                            ) {
                                KueSettings.Icon(KueSettings.Icons.MIC, 20.dp, K.Soft)
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Words(
                            if (mode == 1) "Grouped by kind" else "A to Z",
                            13,
                            K.Soft,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(KueSettings.Icons.SORT, if (mode == 1) "A to Z" else "By kind") {
                            Phone.chooseDrawerMode(1 - mode)
                            Ui.say(if (mode == 1) "All apps A to Z" else "All apps grouped by kind")
                        }
                        IconButton(KueSettings.Icons.GEAR, "KuePhone settings") {
                            close()
                            Nav.settings = true
                        }
                    }
                }
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(if (list) 1 else columns()),
                        state = grid,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        contentPadding = PaddingValues(start = 6.dp, end = 2.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (typed.isNotEmpty()) {
                            // From the card's Search: the web and the AI apps first, then the suggestions, then the
                            // rest.
                            if (webFirst) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "webtop") {
                                    DoRow(
                                        KueSettings.Icons.WEB,
                                        "Search " + Search.ENGINES[Phone.searchEngine].first + " for \"$typed\"",
                                        K.KueBlue,
                                    ) {
                                        Search.web(context, typed)
                                        close()
                                    }
                                }
                                for ((pkg, name, key) in Search.aiApps()) item(
                                    span = { GridItemSpan(maxLineSpan) },
                                    key = "ai$pkg",
                                ) {
                                    Row(
                                        Modifier.across()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(role = Role.Button) {
                                                Search.ask(context, pkg, typed)
                                                close()
                                            }
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        AppIcon(key, 26.dp)
                                        Spacer(Modifier.width(12.dp))
                                        Words("Ask $name: \"$typed\"", 15, modifier = Modifier.weight(1f))
                                    }
                                }
                                for (sug in suggested) item(span = { GridItemSpan(maxLineSpan) }, key = "ts" + sug) {
                                    DoRow(KueSettings.Icons.SEARCH, sug, K.Soft) {
                                        Search.web(context, sug)
                                        close()
                                    }
                                }
                            }
                            act?.let { a ->
                                item(span = { GridItemSpan(maxLineSpan) }, key = "act") {
                                    DoRow(PhoneIcons.GESTURE, Ask.describe(a), K.Accent) { doIt(context, a, close) }
                                }
                            }
                            // A web address typed: put that site on the home screen.
                            if (' ' !in typed && '.' in typed && typed.length > 4 && sum == null && results.isEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "addweb") {
                                    DoRow(KueSettings.Icons.WEB, "Put $typed on the home screen", K.KueBlue) {
                                        close()
                                        Nav.sheet = Sheet.AddWeb(typed)
                                    }
                                }
                            }
                            for (st in settingsFound) item(
                                span = { GridItemSpan(maxLineSpan) },
                                key = "set" + st.name,
                            ) {
                                DoRow(KueSettings.Icons.GEAR, "Phone settings: " + st.name, K.KueBlue) {
                                    val go = runCatching {
                                        context.startActivity(Intent(st.action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                    }
                                    if (go.isFailure)
                                        runCatching {
                                            context.startActivity(
                                                Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            )
                                        }
                                    close()
                                }
                            }
                            if (sum != null)
                                item(span = { GridItemSpan(maxLineSpan) }, key = "sum") {
                                    Row(
                                        Modifier.across()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(role = Role.Button, onClickLabel = "Copy the answer") {
                                                context
                                                    .getSystemService(ClipboardManager::class.java)
                                                    ?.setPrimaryClip(ClipData.newPlainText("Answer", sum))
                                                Ui.say("$sum copied")
                                            }
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Words("= ", 20, K.Soft)
                                        Words(sum, 20, K.Accent, bold = true, modifier = Modifier.weight(1f))
                                    }
                                }
                            for (person in people) item(span = { GridItemSpan(maxLineSpan) }, key = "c" + person.id) {
                                Row(
                                    Modifier.across()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(role = Role.Button) {
                                            Contacts.show(context, person.id)
                                            close()
                                        }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    KueSettings.Icon(PhoneIcons.CONTACT, 22.dp, K.KueBlue)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Words(person.name, 15)
                                        person.number?.let { Words(it, 12, K.Soft) }
                                    }
                                    person.number?.let { n ->
                                        IconButton(PhoneIcons.CALL, "Call " + person.name) {
                                            Contacts.call(context, n)
                                            close()
                                        }
                                        IconButton(PhoneIcons.MESSAGE, "Text " + person.name) {
                                            Contacts.text(context, n)
                                            close()
                                        }
                                    }
                                }
                            }
                            if (Phone.contactsSearch && !Contacts.allowed(context))
                                item(span = { GridItemSpan(maxLineSpan) }, key = "askc") {
                                    Row(Modifier.across(), verticalAlignment = Alignment.CenterVertically) {
                                        Words("Find contacts here too?", 13, K.Soft, modifier = Modifier.weight(1f))
                                        Button("Allow") { Host.askContacts() }
                                    }
                                }
                            items(results.size, key = { "r" + results[it].key }) { i ->
                                App(results[i].key, i, list, iconDp, found = true) { close() }
                            }
                            for (f in folders) item(span = { GridItemSpan(maxLineSpan) }, key = "fo" + f.id) {
                                Folder(f, close)
                            }
                            for ((e, sc) in shortcutsFound) item(
                                span = { GridItemSpan(maxLineSpan) },
                                key = "sc" + e.key + sc.id,
                            ) {
                                Row(
                                    Modifier.across()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable(role = Role.Button) {
                                            Apps.openShortcut(context, sc)
                                            close()
                                        }
                                        .padding(vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    AppIcon(e.key, 30.dp)
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Words(sc.shortLabel?.toString() ?: "", 15)
                                        Words(e.label, 12, K.Soft)
                                    }
                                }
                            }
                            for (ev in eventsFound) item(
                                span = { GridItemSpan(maxLineSpan) },
                                key = "ev" + ev.id + "-" + ev.begin,
                            ) {
                                DoRow(
                                    KueSettings.Icons.CALENDAR,
                                    ev.title +
                                        " · " +
                                        Date(ev.begin).let { d ->
                                            SimpleDateFormat("EEE d MMM, ", Locale.UK).format(d) + Clocks.at(d)
                                        },
                                    K.KueBlue,
                                ) {
                                    DiaryOpen.openEvent(context, ev.id, ev.begin)
                                    close()
                                }
                            }
                            if (!webFirst)
                                item(span = { GridItemSpan(maxLineSpan) }, key = "web") {
                                    Row(
                                        Modifier.across()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(role = Role.Button) {
                                                Search.web(context, typed)
                                                close()
                                            }
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        KueSettings.Icon(KueSettings.Icons.WEB, 22.dp, K.KueBlue)
                                        Spacer(Modifier.width(12.dp))
                                        Words(
                                            "Search " + Search.ENGINES[Phone.searchEngine].first + " for \"$typed\"",
                                            15,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            if (!webFirst)
                                for (sug in suggested) item(span = { GridItemSpan(maxLineSpan) }, key = "s" + sug) {
                                    Row(
                                        Modifier.across()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable(role = Role.Button) {
                                                Search.web(context, sug)
                                                close()
                                            }
                                            .padding(vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        KueSettings.Icon(KueSettings.Icons.SEARCH, 18.dp, K.Soft)
                                        Spacer(Modifier.width(12.dp))
                                        Words(sug, 15, modifier = Modifier.weight(1f))
                                        IconButton(PhoneIcons.UP, "Put in the search box") { query = sug }
                                    }
                                }
                            if (results.isEmpty() && folders.isEmpty() && !webFirst)
                                item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
                                    Words(
                                        "No app called that.",
                                        13,
                                        K.Soft,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 16.dp),
                                    )
                                }
                        } else {
                            if (Phone.recentSearches.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "rsh") {
                                    Row(
                                        Modifier.across().padding(top = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        KueSettings.GroupLabel("Recent searches", K.look, Modifier.weight(1f))
                                        Box(
                                            Modifier.heightIn(min = 40.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable(role = Role.Button) { Phone.clearSearches() }
                                                .padding(start = 12.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Words("Clear", 13, K.Accent)
                                        }
                                    }
                                }
                                item(span = { GridItemSpan(maxLineSpan) }, key = "rs") {
                                    Row(
                                        Modifier.fillMaxWidth()
                                            .horizontalScroll(rememberScrollState())
                                            .padding(horizontal = 10.dp),
                                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                                    ) {
                                        for (r in Phone.recentSearches) Box(
                                            // Words, no pill round them.
                                            Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(12.dp)).clickable(
                                                role = Role.Button
                                            ) {
                                                query = r
                                            },
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Words(r, 15)
                                        }
                                    }
                                }
                            }
                            if (fresh.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "nh") {
                                    KueSettings.GroupLabel(
                                        "New on your phone",
                                        K.look,
                                        Modifier.padding(start = 10.dp, top = 4.dp, bottom = 2.dp),
                                    )
                                }
                                items(fresh.size, key = { "n" + fresh[it].key }) { i ->
                                    App(fresh[i].key, i, list, iconDp) { close() }
                                }
                            }
                            if (frequent.isNotEmpty()) {
                                item(span = { GridItemSpan(maxLineSpan) }, key = "mh") {
                                    KueSettings.GroupLabel(
                                        "Most used",
                                        K.look,
                                        Modifier.padding(start = 10.dp, top = 4.dp, bottom = 2.dp),
                                    )
                                }
                                items(frequent.size, key = { "m" + frequent[it].key }) { i ->
                                    App(frequent[i].key, i, list, iconDp) { close() }
                                }
                            }
                            items(
                                rows.size,
                                key = { i ->
                                    when (val r = rows[i]) {
                                        is Entry.Letter -> "l" + r.letter
                                        is Entry.App -> r.entry.key
                                    }
                                },
                                span = { i ->
                                    if (rows[i] is Entry.Letter) GridItemSpan(maxLineSpan) else GridItemSpan(1)
                                },
                            ) { i ->
                                when (val r = rows[i]) {
                                    is Entry.Letter ->
                                        if (mode == 1)
                                            GroupHead(
                                                r.letter,
                                                groups
                                                    .firstOrNull { it.first == r.letter }
                                                    ?.second
                                                    .orEmpty()
                                                    .map { it.key },
                                            )
                                        else
                                            KueSettings.GroupLabel(
                                                r.letter,
                                                K.look,
                                                Modifier.padding(start = 10.dp, top = 8.dp, bottom = 2.dp),
                                            )
                                    is Entry.App -> App(r.entry.key, i, list, iconDp) { close() }
                                }
                            }
                        }
                    }
                    if (typed.isEmpty() && mode == 0 && letterAt.size > 1)
                        LetterBar(letterAt.keys.toList()) { l ->
                            val before =
                                (if (frequent.isNotEmpty()) frequent.size + 1 else 0) +
                                    (if (fresh.isNotEmpty()) fresh.size + 1 else 0) +
                                    (if (Phone.recentSearches.isNotEmpty()) 2 else 0)
                            letterAt[l]?.let { scope.launch { grid.scrollToItem(it + before) } }
                        }
                }
            }
        }
    }

    /** The letters down the right: tap one, or slide along them, to jump there. */
    @Composable
    private fun LetterBar(letters: List<String>, onLetter: (String) -> Unit) {
        var on by remember { mutableStateOf<String?>(null) }
        BoxWithConstraints(Modifier.width(28.dp).fillMaxHeight().padding(vertical = 8.dp)) {
            val each = constraints.maxHeight.toFloat() / letters.size
            fun pick(y: Float) {
                val l = letters[(y / each).toInt().coerceIn(0, letters.size - 1)]
                if (l != on) {
                    on = l
                    onLetter(l)
                }
            }
            Column(
                Modifier.fillMaxSize()
                    .pointerInput(letters) { detectTapGestures { pick(it.y) } }
                    .pointerInput(letters) {
                        detectVerticalDragGestures(onDragEnd = { on = null }, onDragCancel = { on = null }) { change, _
                            ->
                            change.consume()
                            pick(change.position.y)
                        }
                    },
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (l in letters) Words(l, 12, if (l == on) K.Accent else K.Soft, bold = l == on)
            }
        }
    }

    /** A row in search results that does something when tapped. */
    @Composable
    private fun DoRow(icon: String, words: String, colour: Color, onClick: () -> Unit) {
        Row(
            Modifier.across()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(icon, 22.dp, colour)
            Spacer(Modifier.width(12.dp))
            Words(words, 15, modifier = Modifier.weight(1f))
        }
    }

    /** Does what Action Search read: through the phone's own clock, contacts and maps apps. */
    private fun doIt(context: Context, a: Ask.Act, close: () -> Unit) {
        fun start(i: Intent) {
            val went = runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            if (went.isFailure) Ui.say("No app on this phone can do that") else close()
        }
        when (a) {
            is Ask.Act.Call,
            is Ask.Act.Text -> {
                val who = if (a is Ask.Act.Call) a.who else (a as Ask.Act.Text).who
                if (!Contacts.allowed(context)) {
                    Host.askContacts()
                    Ui.say("Allow contacts, then try again")
                    return
                }
                val person = runCatching {
                    Contacts.search(context, who, 5)
                }
                    .getOrDefault(emptyList())
                    .firstOrNull { it.number != null }
                if (person == null) {
                    Ui.say("No contact called $who with a number")
                    return
                }
                if (a is Ask.Act.Call) Contacts.call(context, person.number!!)
                else Contacts.text(context, person.number!!)
                close()
            }
            is Ask.Act.Timer ->
                start(
                    Intent(AlarmClock.ACTION_SET_TIMER)
                        .putExtra(AlarmClock.EXTRA_LENGTH, a.seconds)
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                )
            is Ask.Act.Alarm ->
                start(
                    Intent(AlarmClock.ACTION_SET_ALARM)
                        .putExtra(AlarmClock.EXTRA_HOUR, a.hour)
                        .putExtra(AlarmClock.EXTRA_MINUTES, a.minute)
                )
            is Ask.Act.Todo -> {
                Phone.chooseTodos(Phone.todos + a.text)
                Ui.say("Added to your to do on the feed")
                close()
            }
            is Ask.Act.Place ->
                start(
                    Intent(
                        Intent.ACTION_VIEW,
                        Uri.parse("geo:0,0?q=" + Uri.encode(a.place)),
                    )
                )
        }
    }

    /** A folder found by its name, with where it is under it. A tap goes there and opens it. */
    @Composable
    private fun Folder(f: FolderItem, close: () -> Unit) {
        Row(
            Modifier.across()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClickLabel = "Open " + f.name) {
                    close()
                    Where.show(f.id)
                    Nav.sheet = Sheet.FolderView(f.id)
                }
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FolderIcon(f, 32.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Words(f.name, 15)
                Words("Folder " + (Where.words(f.id) ?: ""), 12, K.Soft)
            }
        }
    }

    /**
     * A group's heading in All apps by kind: held and dragged, the whole group goes onto the home screen as one folder,
     * its apps taken from wherever they were.
     */
    @Composable
    private fun GroupHead(name: String, keys: List<String>) {
        Row(
            Modifier.fillMaxWidth()
                .padding(start = 4.dp, end = 10.dp, top = 8.dp, bottom = 2.dp)
                .clip(RoundedCornerShape(12.dp))
                .holdAndDrag(
                    key = "group:$name",
                    onTap = {},
                    onHold = {
                        Ui.say(
                            "Hold the heading and drag it onto the home screen to make a folder of these " +
                                keys.size +
                                " apps"
                        )
                    },
                    onDragStart =
                        if (Phone.layoutLocked || keys.isEmpty()) null
                        else { at -> Drags.start(FolderItem(Store.newId(), name, keys), true, at) },
                    onDrag = { Drags.move(it) },
                    onDrop = { Drags.drop() },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.GroupLabel(name, K.look, Modifier.weight(1f).padding(start = 6.dp))
            Words(keys.size.toString() + " · hold and drag for a folder", 12, K.Soft)
        }
    }

    /** Apps across All apps: five, or fewer when the home pages have fewer. */
    private fun columns(): Int = Phone.columns.coerceIn(3, 5)

    /**
     * A row of the page's own among the apps: it keeps to the page's edges, 16 in (the grid starts 6 in and ends 2 in).
     */
    private fun Modifier.across(): Modifier = fillMaxWidth().padding(start = 10.dp, end = 14.dp)

    /** One app in All apps: an icon with its name under it, or (in the list layout) a row with the name beside it. */
    @Composable
    private fun App(
        key: String,
        index: Int,
        list: Boolean,
        iconDp: Int,
        found: Boolean = false,
        close: () -> Unit,
    ) {
        // Found by searching: which folder it is in as well.
        val folder = if (found) Store.layout.folderOf(key)?.name else null
        if (!list) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Home.Cell(
                    AppItem(key),
                    null,
                    index,
                    labels = true,
                    fromDrawer = true,
                    onOpened = close,
                    iconDp = iconDp,
                )
                if (folder != null) Words(folder, 12, K.Soft, centre = true)
            }
            return
        }
        val context = LocalContext.current
        val view = LocalView.current
        val item = AppItem(key)
        Row(
            Modifier.fillMaxWidth()
                .padding(start = 2.dp, end = 6.dp)
                .clip(RoundedCornerShape(12.dp))
                .holdAndDrag(
                    key = item.id,
                    onTap = { from ->
                        val r = from?.let {
                            Rect(it.left.toInt(), it.top.toInt(), it.right.toInt(), it.bottom.toInt())
                        }
                        Apps.open(context, key, view, r)
                        close()
                    },
                    onHold = { Nav.sheet = Sheet.AppMenu(key, null, true) },
                    onDragStart = if (Phone.layoutLocked) null else { at -> Drags.start(item, true, at) },
                    onDrag = { Drags.move(it) },
                    onDrop = { Drags.drop() },
                )
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(key, iconDp.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Words(Apps.labelOf(key), 15)
                if (folder != null) Words(folder, 12, K.Soft)
            }
            Apps.byKey[key]?.takeIf { Phone.isNew(it) }
                ?.let {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(K.KueBlue))
                }
        }
    }
}
