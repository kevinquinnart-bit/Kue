// v2027.1.1
package art.kquinn.kuetv

import android.content.Context
import android.view.HapticFeedbackConstants
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Says what the player has on, for the phone's remote to show. */
@Composable
internal fun TellsThePhone(name: String, live: Boolean, paused: Boolean) {
    SideEffect { Remote.playing = Remote.Showing(name, live, paused, true) }
    DisposableEffect(Unit) { onDispose { Remote.playing = null } }
}

/** On a phone: the TV's remote, and a box to find something for the TV to play. */
internal object RemotePage {
    const val NAME = "TV remote"

    var open by mutableStateOf(false)

    private const val LOOK_MS = 3_000L
    private const val SOON_MS = 500L
    /** The episodes after the one picked that go along with it, to play on by themselves. */
    private const val AFTER = 40

    /** The way to it, on the phone's Home. */
    @Composable fun Way() = Sign(NAME, TvSettingIcons.REMOTE, AccentInk, 28.dp) { open = true }

    /** The page's dealings with the TV: what it has on, and what went wrong last. */
    private class Hand(context: Context, private val scope: CoroutineScope) {
        private val link = Remote.Link(context)
        var showing by mutableStateOf<Remote.Showing?>(null)
            private set

        var trouble by mutableStateOf("")
            private set

        private var again: Job? = null

        suspend fun look() = heard(withContext(Dispatchers.IO) { link.look() })

        fun press(button: Remote.Button) = tell { link.press(button) }

        fun play(what: Remote.Wanted) = tell { link.play(what) }

        private fun tell(ask: () -> Remote.Said) {
            scope.launch {
                heard(withContext(Dispatchers.IO) { ask() })
                // What it did shows a moment later.
                again?.cancel()
                again = launch {
                    delay(SOON_MS)
                    look()
                }
            }
        }

        private fun heard(said: Remote.Said) {
            when (said) {
                is Remote.Said.Shows -> {
                    showing = said.showing
                    trouble = ""
                }
                is Remote.Said.Trouble -> trouble = said.words
            }
        }
    }

    @Composable
    fun Page(library: Library, onDone: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val hand = remember { Hand(context, scope) }
        LaunchedEffect(Screen.visible) {
            while (Screen.visible) {
                hand.look()
                delay(LOOK_MS)
            }
        }
        var typed by remember { mutableStateOf("") }
        var show by remember { mutableStateOf<Show?>(null) }
        BackHandler { if (show != null) show = null else if (typed.isNotEmpty()) typed = "" else onDone() }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    NAME,
                    color = Ink,
                    fontSize = Sizes.TITLE,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                Sign("Close", KueSettings.Icons.CROSS, Soft, onClick = onDone)
            }
            OnNow(hand.showing, hand.trouble)
            SearchBox(typed) {
                typed = it
                show = null
            }
            val series = show
            when {
                series != null -> Episodes(series, library.account, hand)
                typed.trim().length >= 2 -> Results(library, typed, hand) { show = it }
                else -> Buttons(hand)
            }
        }
    }

    /** What the TV has on, or why it can't be reached. */
    @Composable
    private fun OnNow(showing: Remote.Showing?, trouble: String) {
        val (dot, words) =
            when {
                trouble.isNotEmpty() -> Warn to trouble
                showing == null -> Soft to "Looking for the TV…"
                !showing.front -> Soft to "Another app is on the TV"
                showing.name.isEmpty() -> Good to "KueTV is on the TV"
                showing.paused -> Good to showing.name + " · Paused"
                else -> Good to showing.name
            }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).background(dot, CircleShape))
            Spacer(Modifier.width(10.dp))
            Text(words, color = Ink, fontSize = 18.sp, modifier = Modifier.weight(1f))
        }
    }

    @Composable
    private fun SearchBox(typed: String, onType: (String) -> Unit) {
        val focus = LocalFocusManager.current
        KueUpdate.Typing(typed)
        OutlinedTextField(
            value = typed,
            onValueChange = onType,
            label = { Text("Find something for the TV", fontSize = 18.sp) },
            trailingIcon =
                if (typed.isEmpty()) null
                else {
                    { Sign("Clear", KueSettings.Icons.CROSS, Soft) { onType("") } }
                },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleLarge.copy(fontSize = Sizes.here(21.sp)),
            shape = RoundedCornerShape(12.dp),
            colors = fieldColours(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth(),
        )
    }

    // The buttons

    @Composable
    private fun ColumnScope.Buttons(hand: Hand) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        Column(
            Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically),
        ) {
            Pad(hand)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Named("Back", KueSettings.Icons.BACK) { hand.press(Remote.Button.BACK) }
                Named("Home", KueSettings.Icons.HUB) { hand.press(Remote.Button.HOME) }
                val paused = hand.showing?.paused == true
                Named(if (paused) "Play" else "Pause", if (paused) KueSettings.Icons.PLAY else PAUSE) {
                    hand.press(Remote.Button.PLAY_PAUSE)
                }
                Named("Sleep", KueSettings.Icons.SLEEP) {
                    scope.launch {
                        kueToast(context, withContext(Dispatchers.IO) { TvRemote.sleepFromPhone(context) })
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UpAndDown(
                    "Volume",
                    "Louder",
                    KueSettings.Icons.PLUS,
                    Remote.Button.LOUDER,
                    "Quieter",
                    MINUS,
                    Remote.Button.QUIETER,
                    hand,
                )
                Named("Mute", MUTE) { hand.press(Remote.Button.MUTE) }
                UpAndDown(
                    "Channel",
                    "Next channel",
                    RISE,
                    Remote.Button.CHANNEL_UP,
                    "Channel before",
                    FALL,
                    Remote.Button.CHANNEL_DOWN,
                    hand,
                )
            }
        }
    }

    /**
     * The four arrows round OK, as on the TV's own remote. An arrow held goes on; OK held opens what holding it does.
     */
    @Composable
    private fun Pad(hand: Hand) {
        Box(Modifier.size(PAD).clip(CircleShape).background(Panel)) {
            val arrow: @Composable (String, Float, Remote.Button, Modifier) -> Unit = { name, turned, button, place ->
                Box(place.size(ARROW).pressed(name, repeats = true) { hand.press(button) }, Alignment.Center) {
                    Box(Modifier.rotate(turned)) { KueSettings.Icon(RISE, 32.dp, Ink, 2.2f) }
                }
            }
            arrow("Up", 0f, Remote.Button.UP, Modifier.align(Alignment.TopCenter))
            arrow("Right", 90f, Remote.Button.RIGHT, Modifier.align(Alignment.CenterEnd))
            arrow("Down", 180f, Remote.Button.DOWN, Modifier.align(Alignment.BottomCenter))
            arrow("Left", 270f, Remote.Button.LEFT, Modifier.align(Alignment.CenterStart))
            Box(
                Modifier.align(Alignment.Center).size(ARROW).clip(CircleShape).pressed(
                    "OK",
                    onHold = { hand.press(Remote.Button.HOLD_OK) },
                ) {
                    hand.press(Remote.Button.OK)
                },
                Alignment.Center,
            ) {
                Text("OK", color = AccentInk, fontSize = 34.sp, fontWeight = FontWeight.Bold)
            }
        }
    }

    /** One over the other, with what they change between them. */
    @Composable
    private fun UpAndDown(
        name: String,
        up: String,
        upSign: String,
        upPress: Remote.Button,
        down: String,
        downSign: String,
        downPress: Remote.Button,
        hand: Hand,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(TOUCH).pressed(up, repeats = true) { hand.press(upPress) }, Alignment.Center) {
                KueSettings.Icon(upSign, 28.dp, AccentInk, 2.2f)
            }
            Text(name, color = Soft, fontSize = 16.sp)
            Box(Modifier.size(TOUCH).pressed(down, repeats = true) { hand.press(downPress) }, Alignment.Center) {
                KueSettings.Icon(downSign, 28.dp, AccentInk, 2.2f)
            }
        }
    }

    /** A drawn sign over its word. */
    @Composable
    private fun Named(name: String, sign: String, onClick: () -> Unit) {
        Column(
            Modifier.width(72.dp).heightIn(min = TOUCH).pressed(name, onClick = onClick).padding(vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            KueSettings.Icon(sign, 28.dp, AccentInk, 2f)
            Spacer(Modifier.height(4.dp))
            Text(name, color = Soft, fontSize = 16.sp, maxLines = 1)
        }
    }

    /** A drawn sign with its name for whoever has the screen read out. */
    @Composable
    private fun Sign(name: String, sign: String, colour: Color, size: Dp = 20.dp, onClick: () -> Unit) {
        val said = UiLang.tr(name)
        Box(
            Modifier.size(44.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = said },
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(sign, size, colour, 2.2f)
        }
    }

    /**
     * Pressed the moment it is touched, with a tick to the finger. Held, it goes on pressing ([repeats]), or does
     * [onHold] once in place of the press.
     */
    @Composable
    private fun Modifier.pressed(
        name: String,
        repeats: Boolean = false,
        onHold: (() -> Unit)? = null,
        onClick: () -> Unit,
    ): Modifier {
        val view = LocalView.current
        val click by rememberUpdatedState(onClick)
        val hold by rememberUpdatedState(onHold)
        val said = UiLang.tr(name)
        return this.semantics {
                contentDescription = said
                role = Role.Button
                onClick {
                    click()
                    true
                }
            }
            .pointerInput(repeats, onHold != null) {
                val tick = { view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY) }
                awaitEachGesture {
                    awaitFirstDown()
                    if (hold == null) {
                        tick()
                        click()
                    }
                    var held = false
                    while (true) {
                        // True once it is let go, false when the page took the touch for scrolling; null while down.
                        val up =
                            withTimeoutOrNull(if (held && repeats) AGAIN_MS else HOLD_MS) {
                                waitForUpOrCancellation() != null
                            }
                        if (up != null) {
                            if (up && !held && hold != null) {
                                tick()
                                click()
                            }
                            break
                        }
                        if (repeats) click()
                        else if (!held)
                            hold?.let {
                                tick()
                                it()
                            }
                        held = true
                    }
                }
            }
    }

    // What was found

    @Composable
    private fun ColumnScope.Results(library: Library, typed: String, hand: Hand, onShow: (Show) -> Unit) {
        val focus = LocalFocusManager.current
        LaunchedEffect(library) { withContext(Dispatchers.Default) { library.names } }
        val found by
            produceState<Found?>(null, library, typed) {
                delay(PAUSE_MS)
                value = withContext(Dispatchers.Default) { Finder.search(library, typed) }
            }
        val now = found ?: return
        val channels = remember(now) { now.channels.mapNotNull { library.groupOf[it.id] }.distinctBy { it.id } }
        if (now.isEmpty) {
            Note("Nothing matches \"" + typed.trim() + "\".")
            return
        }
        val play: (Remote.Wanted) -> Unit = {
            focus.clearFocus()
            hand.play(it)
        }
        // Something found goes in above what was there, out of sight: each time, the top is shown.
        val list = rememberLazyListState()
        LaunchedEffect(now) { list.scrollToItem(0) }
        LazyColumn(Modifier.fillMaxWidth().weight(1f), state = list) {
            if (now.near) item(key = "near") { Note("Nothing is called \"" + typed.trim() + "\". These are close:") }
            if (channels.isNotEmpty()) item(key = "h:live") { Heading("Channels") }
            itemsIndexed(channels, key = { _, g -> "live:" + g.id }) { _, g ->
                FocusRow(
                    g.name,
                    { play(Remote.Wanted.Channel(g.id, g.versions[g.start].channel.url, g.name)) },
                    tag = g.place,
                    leading = { Logo(g.logo) },
                )
            }
            if (now.films.isNotEmpty()) item(key = "h:films") { Heading("Movies") }
            itemsIndexed(now.films, key = { _, f -> "film:" + f.id }) { _, f ->
                FocusRow(
                    f.name,
                    { play(Remote.Wanted.Titles(listOf(Remote.Title(f.name, f.url, f.poster, f.name)))) },
                    leading = { SearchPoster(f.poster, f.name, "movie") },
                )
            }
            if (now.shows.isNotEmpty()) item(key = "h:shows") { Heading("Series") }
            itemsIndexed(now.shows, key = { _, s -> "show:" + s.id }) { _, s ->
                FocusRow(
                    s.name,
                    {
                        focus.clearFocus()
                        onShow(s)
                    },
                    leading = { SearchPoster(s.poster, s.name, "series") },
                    below = "Tap for its episodes",
                )
            }
        }
    }

    /** A series' episodes, a season at a time, opening on the season of the first one not watched. */
    @Composable
    private fun ColumnScope.Episodes(show: Show, account: Account?, hand: Hand) {
        val context = LocalContext.current
        val loaded by
            produceState<List<Episode>?>(null, show.id) {
                value =
                    withContext(Dispatchers.IO) {
                        runCatching { account?.let { Provider.episodes(it, show.id) } }.getOrNull().orEmpty()
                    }
            }
        Text(show.name, color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        val all = loaded
        if (all == null) {
            Note("Loading the episodes…")
            return
        }
        if (all.isEmpty()) {
            Note("Couldn't load the episodes for this series.")
            return
        }
        val next = remember(all) { all.firstOrNull { !Watched.isWatched(context, it.url) } ?: all[0] }
        var season by remember(all) { mutableStateOf(next.season) }
        val seasons = remember(all) { all.map { it.season }.distinct() }
        if (seasons.size > 1)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (s in seasons) KindChip("Season $s", s == season) { season = s }
            }
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            itemsIndexed(all.filter { it.season == season }, key = { _, e -> e.id }) { _, e ->
                FocusRow(
                    "E" + e.number + " · " + e.title.ifBlank { "Episode " + e.number },
                    { hand.play(from(show, all, e)) },
                    chosen = e === next,
                    below =
                        if (Watched.isWatched(context, e.url)) "Watched" else if (e === next) "Next to watch" else null,
                )
            }
        }
    }

    /** [episode] and the ones after it, as the series' own page plays them. */
    internal fun from(show: Show, all: List<Episode>, episode: Episode): Remote.Wanted =
        Remote.Wanted.Titles(
            all.drop(all.indexOf(episode)).take(AFTER).map { e ->
                Remote.Title(
                    show.name + " · S" + e.season + " E" + e.number,
                    e.url,
                    show.poster,
                    show.name,
                    e.season,
                    e.number,
                )
            }
        )

    private val PAD: Dp = 240.dp
    private val ARROW: Dp = 80.dp
    private val TOUCH: Dp = 56.dp
    private const val PAUSE_MS = 200L
    private const val HOLD_MS = 500L
    private const val AGAIN_MS = 160L
    private const val RISE = "M5 15.5l7-7 7 7"
    private const val FALL = "M5 8.5l7 7 7-7"
    private const val MINUS = "M5 12h14"
    private const val PAUSE = "M8.5 5v14M15.5 5v14"
    private const val MUTE = "M4 9.5v5h3.5L12 18.5v-13L7.5 9.5zM16 9.5l5 5M21 9.5l-5 5"
}
