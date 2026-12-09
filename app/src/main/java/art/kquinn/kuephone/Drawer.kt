package art.kquinn.kuephone

import android.app.SearchManager
import android.content.Intent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/**
 * All apps: rises from the bottom over the home screen. A search box at the top (the keyboard's Go opens the first
 * match), every app A to Z under its letter, and a letter bar down the right to jump. Pull down at the top to close.
 * Hold an app for its menu, or hold and drag it out onto the home screen.
 */
object Drawer {
    /** Opened by a swipe down set to search: the keyboard comes up at once. */
    var searchFirst by mutableStateOf(false)

    private sealed class Entry {
        data class Letter(val letter: String) : Entry()
        data class App(val entry: AppEntry) : Entry()
    }

    @Composable
    fun Panel() {
        val open = Nav.drawer
        val draggingOut = Drags.now?.fromDrawer == true
        val shown by animateFloatAsState(if (open) 1f else 0f, tween(260), label = "drawer")
        if (!open && shown == 0f && !draggingOut) return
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
        LaunchedEffect(open) {
            if (open && (Phone.keyboardFirst || searchFirst)) runCatching { asks.requestFocus() }
            if (!open) { query = ""; searchFirst = false; focus.clearFocus() }
        }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                translationY = (1f - shown) * size.height
                // Dragging an app out: All apps steps aside so the home screen shows where it will land.
                alpha = if (draggingOut) 0f else 1f
            }.background(K.Page.copy(alpha = 0.97f)),
        ) {
            val all = Apps.all
            val typed = query.trim()
            val visible = remember(all, Phone.hidden) { all.filter { it.key !in Phone.hidden } }
            val results = remember(all, typed) { if (typed.isEmpty()) emptyList() else Alphabet.search(all, typed) { it.label } }
            val groups = remember(visible) { Alphabet.group(visible) { it.label } }
            val rows = remember(groups) { groups.flatMap { (l, list) -> listOf<Entry>(Entry.Letter(l)) + list.map { Entry.App(it) } } }
            val letterAt = remember(rows) { rows.withIndex().filter { it.value is Entry.Letter }.associate { (it.value as Entry.Letter).letter to it.index } }
            val grid = rememberLazyGridState()
            LaunchedEffect(typed) { grid.scrollToItem(0) }
            Column(Modifier.fillMaxSize().systemBarsPadding().nestedScroll(KueSettings.rememberPullToClose { close() })) {
                // The search box and Settings.
                Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(24.dp))
                            .padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
                        Spacer(Modifier.width(10.dp))
                        Box(Modifier.weight(1f)) {
                            if (query.isEmpty()) Words("Search " + visible.size + " apps", 15, K.Soft)
                            BasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                                cursorBrush = SolidColor(K.Accent),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(onGo = {
                                    val first = results.firstOrNull()
                                    if (first != null) Apps.open(context, first) else if (typed.isNotEmpty()) webSearch(context, typed)
                                    close()
                                }),
                                modifier = Modifier.fillMaxWidth().focusRequester(asks),
                            )
                        }
                        if (query.isNotEmpty()) {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(18.dp)).clickable(role = Role.Button, onClickLabel = "Clear") { query = "" }, contentAlignment = Alignment.Center) {
                                KueSettings.Icon(KueSettings.Icons.CROSS, 16.dp, K.Soft, 2f)
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    IconButton(KueSettings.Icons.GEAR, "KuePhone settings") { close(); Nav.settings = true }
                }
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(Phone.columns),
                        state = grid,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 6.dp, end = 2.dp, bottom = 24.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (typed.isNotEmpty()) {
                            items(results.size, key = { "r" + results[it].key }) { i ->
                                Home.Cell(AppItem(results[i].key), null, i, labels = true, fromDrawer = true, onOpened = { close() })
                            }
                            item(span = { GridItemSpan(maxLineSpan) }, key = "web") {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp).clip(RoundedCornerShape(18.dp)).then(with(KueSettings) { Modifier.kueBox(K.look) })
                                        .clickable(role = Role.Button) { webSearch(context, typed); close() }.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    KueSettings.Icon(KueSettings.Icons.WEB, 22.dp, K.KueBlue)
                                    Spacer(Modifier.width(12.dp))
                                    Words("Search the web for \"$typed\"", 15, modifier = Modifier.weight(1f))
                                }
                            }
                            if (results.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }, key = "none") {
                                Words("No app called that.", 14, K.Soft, modifier = Modifier.padding(16.dp))
                            }
                        } else {
                            items(rows.size, key = { i -> when (val r = rows[i]) { is Entry.Letter -> "l" + r.letter; is Entry.App -> r.entry.key } },
                                span = { i -> if (rows[i] is Entry.Letter) GridItemSpan(maxLineSpan) else GridItemSpan(1) }) { i ->
                                when (val r = rows[i]) {
                                    is Entry.Letter -> KueSettings.GroupLabel(r.letter, K.look, Modifier.padding(start = 10.dp, top = 8.dp, bottom = 2.dp))
                                    is Entry.App -> Home.Cell(AppItem(r.entry.key), null, i, labels = true, fromDrawer = true, onOpened = { close() })
                                }
                            }
                        }
                    }
                    if (typed.isEmpty() && letterAt.size > 1) LetterBar(letterAt.keys.toList()) { l -> letterAt[l]?.let { scope.launch { grid.scrollToItem(it) } } }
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
                if (l != on) { on = l; onLetter(l) }
            }
            Column(
                Modifier.fillMaxSize()
                    .pointerInput(letters) { detectTapGestures { pick(it.y) } }
                    .pointerInput(letters) { detectVerticalDragGestures(onDragEnd = { on = null }, onDragCancel = { on = null }) { change, _ -> change.consume(); pick(change.position.y) } },
                verticalArrangement = Arrangement.SpaceEvenly,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                for (l in letters) Words(l, 11, if (l == on) K.Accent else K.Soft, bold = l == on)
            }
        }
    }

    /** The phone's own web search for [text]. */
    fun webSearch(context: android.content.Context, text: String) {
        val search = Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, text).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val web = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.google.com/search?q=" + android.net.Uri.encode(text))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (runCatching { context.startActivity(search) }.isFailure) runCatching { context.startActivity(web) }
    }
}
