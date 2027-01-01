// v2026.12.31
package art.kquinn.kuetv

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import art.kquinn.kuetv.TrText as Text
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Above the posters on a TV: the poster of the film or series the remote is on, its name, its year, kind, rating and
 * length, and what it is about, four lines of it. Details the list didn't have are asked of the film index. It keeps
 * its height whether or not there is anything to say, so the posters don't jump about.
 */
@Composable
internal fun AboutStrip(name: String?, about: About?, poster: String = "", catalogue: Pair<String, String>? = null) {
    val fetched by
        produceState<CatItem?>(null, name, catalogue) {
            val (type, id) = catalogue ?: return@produceState
            if (about != null && about.plot.isNotBlank() && poster.isNotBlank()) return@produceState
            value = withContext(Dispatchers.IO) { runCatching { AddOns.meta(type, id) }.getOrNull() }
        }
    val shown = if (about == null || about.plot.isBlank()) fetched?.about ?: about else about
    val picture = poster.ifBlank { fetched?.poster.orEmpty() }
    val tall = 138.dp * LocalTextScale.current
    Row(
        Modifier.fillMaxWidth()
            .height(tall)
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .clip(RoundedCornerShape(12.dp))
            .then(if (name != null) Modifier.background(Panel) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (name == null) return@Row
        if (picture.isNotBlank()) {
            Box(Modifier.fillMaxHeight().aspectRatio(2f / 3f).background(Looks.faint)) {
                AsyncImage(
                    model = picture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Text(
                name,
                color = Ink,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (shown != null && shown.line.isNotBlank())
                Text(
                    shown.line,
                    color = AccentInk,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            // Four lines, and the rest scrolls up slowly by itself instead of being cut off.
            if (shown != null && shown.plot.isNotBlank()) {
                Box(Modifier.padding(top = 2.dp).weight(1f, fill = false)) {
                    AutoScrollText(shown.plot, Soft, 16.sp, 4, msPerDot = 45)
                }
            }
        }
    }
}

// Home

/**
 * Home, where the app opens. On a TV, like the Fire TV's own home: a tile for each section in a row across the screen
 * (◀ ▶ to move, OK to open), and under it a row of favourite channels to play straight away. The channel last watched
 * carries on at the top. On a phone the tiles sit three to a row.
 */
@Composable
internal fun HomeScreen(
    library: Library,
    state: BrowseState,
    favourites: Favourites,
    homeFocus: FocusRequester,
    resume: FocusRequester,
    onPlay: (items: List<Playable>, index: Int, live: Boolean, key: String) -> Unit,
    onOpen: (Section) -> Unit,
    onCarryOn: (Positions.Watching) -> Unit,
    modifier: Modifier = Modifier,
    onFilm: (Film) -> Unit = {},
    onShow: (Show) -> Unit = {},
    /** Exit's tile, for Back to land on where KueTV is the TV's home screen. */
    exit: FocusRequester? = null,
) {
    val context = LocalContext.current
    val phone = LocalPhone.current
    // The rows below are made of these, not of [library] itself, so lists that come in again with nothing changed leave
    // them as they are.
    val account = library.account
    val ahead = library.serverAheadSec
    val login = account != null
    val favs = favourites.keys
    val tiles = Section.entries.filter { it != Section.HOME }
    val channels =
        steady(library, favs, favourites.order, same = ChannelGroup::sameAs) {
            library.liveIndex.favouritesInOrder(favs, favourites::rank)
        }
    val playables = remember(channels, account, ahead) { channels.map { livePlayable(it, account, ahead) } }
    val recentNow = Recent.changes
    val recent = steady(library, recentNow, same = ChannelGroup::sameAs) { library.liveIndex.at(Recent.all(context)) }
    val favFilms = steady(library, favs, same = { a, b -> a == b }) { library.favouriteFilms(favs) }
    val favShows = steady(library, favs, same = { a, b -> a == b }) { library.favouriteShows(favs) }
    val play by rememberUpdatedState(onPlay)
    val open by rememberUpdatedState(onOpen)
    val carryOn by rememberUpdatedState(onCarryOn)
    val openFilm by rememberUpdatedState(onFilm)
    val openShow by rememberUpdatedState(onShow)
    // TV: everything down to the section tiles stays put; the rows below scroll in their own space, so
    // nothing is pushed off the top. The margins keep clear of the edges a TV can cut off.
    Column(
        modifier
            .fillMaxSize()
            .then(if (phone) Modifier.verticalScroll(rememberScrollState()) else Modifier)
            // TV: a little tighter at the top than the bottom, so there is room for the next row to peek in below.
            .padding(
                start = if (phone) 8.dp else 48.dp,
                end = if (phone) 8.dp else 48.dp,
                top = if (phone) 8.dp else 14.dp,
                bottom = if (phone) 8.dp else 20.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(if (phone) 14.dp else 6.dp),
    ) {
        val rowSteps = remember { RowSteps() }
        val hero = remember { mutableStateOf<HomeHero?>(null) }
        HomeTop(library, channels, hero)

        // TV: a clear gap under the banner before the section tiles.
        if (!phone) Spacer(Modifier.height(8.dp))
        if (phone) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val between = 10.dp
                val side = 6.dp
                // The names are all one size: the usual one, or as small as the longest needs to show whole.
                val usual =
                    LocalTextStyle.current.merge(TextStyle(fontSize = Sizes.here(16.sp), fontWeight = FontWeight.Bold))
                val measurer = rememberTextMeasurer(cacheSize = 16)
                val longest = tiles.maxOfOrNull {
                    measurer.measure(UiLang.tr(it.label), usual, softWrap = false, maxLines = 1).size.width
                }
                val room = with(LocalDensity.current) { ((maxWidth - between * 2) / 3 - side * 2).toPx() }
                val nameSize = usual.fontSize * minOf(1f, 0.99f * room / (longest ?: 0).coerceAtLeast(1))
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    tiles.chunked(3).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(between)) {
                            row.forEach { s ->
                                Tile(
                                    { open(s) },
                                    Modifier.weight(1f).aspectRatio(1.1f),
                                    tone = Tones.section(s.label).takeIf { Looks.colourful },
                                    side = side,
                                ) { focused ->
                                    SectionIcon(
                                        s,
                                        if (Looks.colourful) Color.White else if (focused) Color.Black else AccentInk,
                                        Modifier.size(40.dp),
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Text(
                                        s.label,
                                        color = if (Looks.colourful) Color.White else if (focused) Color.Black else Ink,
                                        fontSize = nameSize,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            // A short last row keeps its tiles the same size as the others.
                            repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                }
            }
        } else {
            // All the tiles are drawn, so the one to land on can always take focus, even when it is off to the right.
            Row(
                Modifier.fillMaxWidth()
                    .onArrow(Key.DirectionDown) { rowSteps.enter() }
                    .horizontalScroll(rememberScrollState())
                    // Inside the scrolling, which is a group of its own: outside it, coming back up always landed on
                    // the first tile instead of the one left.
                    .focusRestorer()
                    .focusGroup()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Wider with large text, so the names show whole.
                val size = Modifier.size(width = 150.dp * LocalTextScale.current.coerceAtLeast(1f), height = 54.dp)
                tiles.forEach { s ->
                    // The picture beside the name, so the tile is short and the banner above can be tall.
                    Tile(
                        { open(s) },
                        size.then(if (s == state.cameFrom) Modifier.focusRequester(homeFocus) else Modifier),
                        tone = Tones.section(s.label).takeIf { Looks.colourful },
                        side = 8.dp,
                    ) { focused ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            SectionIcon(
                                s,
                                if (Looks.colourful) Color.White else if (focused) Color.Black else AccentInk,
                                Modifier.size(22.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                s.label,
                                color = if (Looks.colourful) Color.White else if (focused) Color.Black else Ink,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                // Exit, the last of them, after Settings.
                Tile(
                    { Exit.press(context) },
                    size.then(if (exit != null) Modifier.focusRequester(exit) else Modifier),
                    side = 8.dp,
                ) { focused ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        KueSettings.Icon(Exit.ICON, 22.dp, if (focused) Color.Black else Ink, width = 2.2f)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            Exit.NAME,
                            color = if (focused) Color.Black else Ink,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // The rows below the tiles, each with its heading, as on Freely: pictures with their names under them.
        // On a TV they show whole: a row that would be cut off at the bottom stays hidden until the remote moves
        // down to it, and the rows then move up a row at a time.
        val blockSpacing = Arrangement.spacedBy(if (phone) 14.dp else 4.dp)
        val rowGap = Arrangement.spacedBy(if (phone) 12.dp else 16.dp)
        val rowPadding = PaddingValues(horizontal = 10.dp, vertical = if (phone) 6.dp else 4.dp)
        // The TV's apps for the app rows, read once each time KueTV comes to the front, sorted into the rows in the
        // person's order. Hold OK on one to move it; Back or OK puts it down.
        val deviceApps by
            produceState(emptyList<DeviceApps.App>(), Resumes.count) {
                value = withContext(Dispatchers.IO) { DeviceApps.list(context) }
            }
        val arrangedApps = remember(deviceApps, AppOrder.changes) { AppOrder.arrange(context, deviceApps) }
        var movingApp by remember { mutableStateOf<String?>(null) }
        val moveFocus = remember { FocusRequester() }
        BackHandler(enabled = movingApp != null) { movingApp = null }
        SideEffect { HomeMove.active = movingApp != null }
        val rows: List<@Composable () -> Unit> =
            listOf(
                {
                    Column(verticalArrangement = blockSpacing) {
                        Heading(if (channels.isEmpty()) "Favourite channels" else "Favourite channels · On now")
                        if (channels.isEmpty()) {
                            Note(
                                if (phone) "Hold a channel in Live TV to star it."
                                else "Hold OK on a channel in Live TV to star it."
                            )
                        } else {
                            // Opens on the channel that was playing, so coming back from the player lands on it.
                            val list = remember {
                                LazyListState(
                                    channels.indexOfFirst { "home:" + it.id == state.resumeKey }.coerceAtLeast(0)
                                )
                            }
                            LazyRow(
                                Modifier.fillMaxWidth().focusRestorer(),
                                state = list,
                                contentPadding = rowPadding,
                                horizontalArrangement = rowGap,
                            ) {
                                itemsIndexed(channels, key = { _, c -> c.id }) { i, channel ->
                                    val key = "home:" + channel.id
                                    val onNow =
                                        guideFor(
                                                account,
                                                channel.versions[channel.start].channel.id,
                                                channel.guideName,
                                            )
                                            ?.let { g ->
                                                val at = System.currentTimeMillis()
                                                g.firstOrNull { it.startMs <= at && it.stopMs > at }
                                            }
                                    HomeCard(
                                        { play(playables, i, true, key) },
                                        Modifier.width(if (phone) 150.dp else 152.dp)
                                            .then(
                                                if (key == state.resumeKey) Modifier.focusRequester(resume)
                                                else Modifier
                                            ),
                                        16f / 9f,
                                        onNow?.title?.ifBlank { null } ?: channel.shownName,
                                        if (onNow?.title.isNullOrBlank()) null else channel.shownName,
                                        onHold = {
                                            favourites.toggleAll(
                                                channel.versions.map { Favourites.key(it.channel, login) }
                                            )
                                        },
                                        onFocus = { hero.value = HomeHero.OnChannel(channel) },
                                        bar =
                                            onNow?.let {
                                                ((System.currentTimeMillis() - it.startMs).toFloat() /
                                                        (it.stopMs - it.startMs).coerceAtLeast(1))
                                                    .coerceIn(0f, 1f)
                                            },
                                    ) {
                                        OnNowPicture(channel, onNow)
                                    }
                                }
                            }
                        }
                    }
                },
                {
                    Column(verticalArrangement = blockSpacing) {
                        // The channels watched lately, newest first, as Live TV's "Recently watched".
                        if (recent.isNotEmpty()) {
                            val recentPlay =
                                remember(recent, account, ahead) { recent.map { livePlayable(it, account, ahead) } }
                            Heading("Recently watched")
                            val recentList = remember {
                                LazyListState(
                                    recent.indexOfFirst { "recent:" + it.id == state.resumeKey }.coerceAtLeast(0)
                                )
                            }
                            LazyRow(
                                Modifier.fillMaxWidth().focusRestorer(),
                                state = recentList,
                                contentPadding = rowPadding,
                                horizontalArrangement = rowGap,
                            ) {
                                itemsIndexed(recent, key = { _, c -> c.id }) { i, channel ->
                                    val key = "recent:" + channel.id
                                    val onNow =
                                        guideFor(
                                                account,
                                                channel.versions[channel.start].channel.id,
                                                channel.guideName,
                                            )
                                            ?.let { g ->
                                                val at = System.currentTimeMillis()
                                                g.firstOrNull { it.startMs <= at && it.stopMs > at }
                                            }
                                    HomeCard(
                                        { play(recentPlay, i, true, key) },
                                        Modifier.width(if (phone) 150.dp else 152.dp)
                                            .then(
                                                if (key == state.resumeKey) Modifier.focusRequester(resume)
                                                else Modifier
                                            ),
                                        16f / 9f,
                                        onNow?.title?.ifBlank { null } ?: channel.shownName,
                                        if (onNow?.title.isNullOrBlank()) null else channel.shownName,
                                        onHold = {
                                            favourites.toggleAll(
                                                channel.versions.map { Favourites.key(it.channel, login) }
                                            )
                                        },
                                        onFocus = { hero.value = HomeHero.OnChannel(channel) },
                                        bar =
                                            onNow?.let {
                                                ((System.currentTimeMillis() - it.startMs).toFloat() /
                                                        (it.stopMs - it.startMs).coerceAtLeast(1))
                                                    .coerceIn(0f, 1f)
                                            },
                                    ) {
                                        OnNowPicture(channel, onNow)
                                    }
                                }
                            }
                        }
                    }
                },
                {
                    Column(verticalArrangement = blockSpacing) {
                        // Films and episodes left part way through: OK carries on from where it was left.
                        val carry = remember(Positions.changes) { Positions.watching(context) }
                        if (carry.isNotEmpty()) {
                            Heading("Carry on watching")
                            val carryList = remember {
                                LazyListState(
                                    carry.indexOfFirst { "carry:" + it.url == state.resumeKey }.coerceAtLeast(0)
                                )
                            }
                            LazyRow(
                                Modifier.fillMaxWidth().focusRestorer(),
                                state = carryList,
                                contentPadding = rowPadding,
                                horizontalArrangement = rowGap,
                            ) {
                                itemsIndexed(carry, key = { _, w -> w.url }) { _, w ->
                                    val key = "carry:" + w.url
                                    val left =
                                        ((w.lengthMs - w.positionMs) / 60_000).coerceAtLeast(1).toString() +
                                            " min left" +
                                            if (w.lengthMs > 0) " · " + (w.positionMs * 100 / w.lengthMs) + "%" else ""
                                    HomeCard(
                                        { carryOn(w) },
                                        Modifier.width(if (phone) 150.dp else 152.dp)
                                            .then(
                                                if (key == state.resumeKey) Modifier.focusRequester(resume)
                                                else Modifier
                                            ),
                                        16f / 9f,
                                        w.name,
                                        left,
                                        onFocus = { hero.value = HomeHero.Plain(w.name, left, "", w.poster) },
                                        // How far through.
                                        bar =
                                            if (w.lengthMs > 0) (w.positionMs.toFloat() / w.lengthMs).coerceIn(0f, 1f)
                                            else 0f,
                                    ) {
                                        if (w.poster.isNotBlank())
                                            AsyncImage(
                                                model = w.poster,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize(),
                                            )
                                        else
                                            Text(
                                                w.name,
                                                color = Soft,
                                                fontSize = 14.sp,
                                                maxLines = 3,
                                                modifier = Modifier.padding(8.dp),
                                            )
                                    }
                                }
                            }
                        }
                    }
                },
                // TV: live channels that open straight into their own app's live player, as Freely does.
                {
                    if (!phone)
                        Column(verticalArrangement = blockSpacing) {
                            val liveHere = LiveInApps.all
                            val aerial by
                                produceState(false) {
                                    value = withContext(Dispatchers.Default) { Aerial.available(context) }
                                }
                            Heading("Live in their own apps")
                            LazyRow(
                                Modifier.fillMaxWidth().focusRestorer(),
                                contentPadding = rowPadding,
                                horizontalArrangement = rowGap,
                            ) {
                                // The TV's own aerial channels, first: they work with no internet. Each card filled
                                // with one of the Kue colour blends, in turn, so the names stand out.
                                if (aerial)
                                    item(key = "aerial") {
                                        val look = CARD_FILLS[0]
                                        HomeCard(
                                            {
                                                if (!Aerial.open(context))
                                                    kueToast(context, "The TV's aerial channels wouldn't open.")
                                            },
                                            Modifier.width(136.dp),
                                            16f / 9f,
                                            "Aerial TV",
                                            "This TV",
                                            fill = look.first,
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                KueIcon(Glyph.AERIAL, look.second, Modifier.size(26.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(
                                                    "Aerial",
                                                    color = look.second,
                                                    fontSize = 21.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                itemsIndexed(liveHere, key = { _, c -> c.link }) { i, c ->
                                    val look = CARD_FILLS[(i + if (aerial) 1 else 0) % CARD_FILLS.size]
                                    HomeCard(
                                        { LiveInApps.open(context, c) },
                                        Modifier.width(136.dp),
                                        16f / 9f,
                                        c.name,
                                        c.app,
                                        fill = look.first,
                                    ) {
                                        Text(
                                            c.name,
                                            color = look.second,
                                            fontSize = 21.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(horizontal = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                },
                // TV: RTÉ Player catch-up, one row: everything RTÉ One and RTÉ2 showed. Programmes RTÉ keeps to Ireland
                // may not play away from Ireland.
                {
                    if (!phone)
                        Column(verticalArrangement = blockSpacing) {
                            LaunchedEffect(Unit) { RteCatchUp.load() }
                            val shows = RteCatchUp.list
                            if (shows.isNotEmpty()) {
                                Heading("RTÉ Player catch-up")
                                LazyRow(
                                    Modifier.fillMaxWidth().focusRestorer(),
                                    contentPadding = rowPadding,
                                    horizontalArrangement = rowGap,
                                ) {
                                    itemsIndexed(shows, key = { _, c -> c.guid }) { _, c ->
                                        HomeCard(
                                            { RteCatchUp.open(context, c) },
                                            Modifier.width(136.dp),
                                            16f / 9f,
                                            c.title,
                                            "RTÉ Player",
                                        ) {
                                            if (c.image.isNotBlank())
                                                AsyncImage(
                                                    model = c.image,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize(),
                                                )
                                            else
                                                Text(
                                                    c.title,
                                                    color = Ink,
                                                    fontSize = 16.sp,
                                                    maxLines = 2,
                                                    modifier = Modifier.padding(8.dp),
                                                )
                                        }
                                    }
                                }
                            }
                        }
                },
                // TV: Pluto TV's live channels, each opening straight into Pluto TV playing it.
                {
                    if (!phone)
                        Column(verticalArrangement = blockSpacing) {
                            LaunchedEffect(Unit) { PlutoChannels.load() }
                            val pluto = PlutoChannels.list
                            if (pluto.isNotEmpty()) {
                                Heading("Pluto TV")
                                LazyRow(
                                    Modifier.fillMaxWidth().focusRestorer(),
                                    contentPadding = rowPadding,
                                    horizontalArrangement = rowGap,
                                ) {
                                    itemsIndexed(pluto, key = { _, c -> c.slug }) { _, c ->
                                        HomeCard(
                                            { PlutoChannels.open(context, c) },
                                            Modifier.width(136.dp),
                                            16f / 9f,
                                            c.name,
                                            null,
                                        ) {
                                            if (c.logo.isNotBlank())
                                                AsyncImage(
                                                    model = c.logo,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Fit,
                                                    modifier = Modifier.fillMaxSize().padding(12.dp),
                                                )
                                            else
                                                Text(
                                                    c.name,
                                                    color = Ink,
                                                    fontSize = 16.sp,
                                                    maxLines = 2,
                                                    modifier = Modifier.padding(8.dp),
                                                )
                                        }
                                    }
                                }
                            }
                        }
                },
                // TV: every app on the TV, with the TV's own settings at the end, as on Freely. KueTV can be the TV's
                // home screen, so this is the way to Freely, Prime Video and the rest. TV: the TV's apps, each sorted
                // into its row by what it is: an app installed later lands in the right row by itself, the next time
                // Home shows. The TV's own settings at the end of the last row.
                *(AppOrder.rows
                        .zip(listOf("TV channel apps", "Movies and series apps", "Music apps", "Other apps"))
                        .map { (kind, title) ->
                            @Composable {
                                if (!phone) {
                                    var rowFocused by remember { mutableStateOf(false) }
                                    Column(
                                        Modifier.onFocusChanged { rowFocused = it.hasFocus },
                                        verticalArrangement = blockSpacing,
                                    ) {
                                        val these = arrangedApps[kind].orEmpty()
                                        if (these.isNotEmpty()) {
                                            val moving = these.firstOrNull { it.packageName == movingApp }
                                            Heading(
                                                when {
                                                    moving != null ->
                                                        "Moving " +
                                                            moving.name +
                                                            " · ◀ ▶ along · ▲ ▼ another row · OK to put it down"
                                                    rowFocused && movingApp == null ->
                                                        "$title · hold OK on one to move it"
                                                    else -> title
                                                }
                                            )
                                            val listState = rememberLazyListState()
                                            // The app being moved stays in sight and keeps the remote, in this row or
                                            // the one it moved to.
                                            LaunchedEffect(movingApp, AppOrder.changes) {
                                                val at = these.indexOfFirst { it.packageName == movingApp }
                                                if (at < 0) return@LaunchedEffect
                                                val seen = listState.layoutInfo.visibleItemsInfo.map { it.index }
                                                if (at !in seen.dropLast(1))
                                                    listState.scrollToItem((at - 1).coerceAtLeast(0))
                                                withFrameNanos {}
                                                runCatching { moveFocus.requestFocus() }
                                            }
                                            LazyRow(
                                                Modifier.fillMaxWidth().focusRestorer(),
                                                state = listState,
                                                contentPadding = rowPadding,
                                                horizontalArrangement = rowGap,
                                            ) {
                                                itemsIndexed(these, key = { _, a -> a.packageName }) { _, a ->
                                                    val isMoving = a.packageName == movingApp
                                                    // Amazon's own apps can pass through Amazon's home screen as they
                                                    // open: it is let be for a moment.
                                                    HomeCard(
                                                        {
                                                            if (a.packageName.startsWith("com.amazon."))
                                                                Launcher.openLeavingHome(context, a.packageName)
                                                            else TvAppsOnDevice.open(context, a.packageName)
                                                        },
                                                        Modifier.width(136.dp)
                                                            .then(
                                                                if (!isMoving) Modifier
                                                                else
                                                                    Modifier.focusRequester(moveFocus)
                                                                        .onPreviewKeyEvent { e ->
                                                                            val down = e.type == KeyEventType.KeyDown
                                                                            when (e.key) {
                                                                                Key.DirectionLeft,
                                                                                Key.DirectionRight,
                                                                                Key.DirectionUp,
                                                                                Key.DirectionDown -> {
                                                                                    if (down) {
                                                                                        val dx =
                                                                                            if (
                                                                                                e.key ==
                                                                                                    Key.DirectionLeft
                                                                                            )
                                                                                                -1
                                                                                            else if (
                                                                                                e.key ==
                                                                                                    Key.DirectionRight
                                                                                            )
                                                                                                1
                                                                                            else 0
                                                                                        val dy =
                                                                                            if (
                                                                                                e.key == Key.DirectionUp
                                                                                            )
                                                                                                -1
                                                                                            else if (
                                                                                                e.key ==
                                                                                                    Key.DirectionDown
                                                                                            )
                                                                                                1
                                                                                            else 0
                                                                                        AppOrder.move(
                                                                                            context,
                                                                                            deviceApps,
                                                                                            a.packageName,
                                                                                            dx,
                                                                                            dy,
                                                                                        )
                                                                                    }
                                                                                    true
                                                                                }
                                                                                // OK puts it down. Held-down repeats
                                                                                // (from the hold that picked it up) are
                                                                                // passed over.
                                                                                Key.DirectionCenter,
                                                                                Key.Enter,
                                                                                Key.NumPadEnter -> {
                                                                                    if (
                                                                                        down &&
                                                                                            e.nativeKeyEvent
                                                                                                .repeatCount == 0
                                                                                    )
                                                                                        movingApp = null
                                                                                    true
                                                                                }
                                                                                else -> false
                                                                            }
                                                                        }
                                                            ),
                                                        16f / 9f,
                                                        a.name,
                                                        if (isMoving) "Moving" else null,
                                                        onHold = { movingApp = a.packageName },
                                                    ) {
                                                        a.picture?.let {
                                                            Image(
                                                                it.asImageBitmap(),
                                                                contentDescription = null,
                                                                contentScale = ContentScale.Fit,
                                                                modifier = Modifier.fillMaxSize().padding(8.dp),
                                                            )
                                                        }
                                                            ?: Text(
                                                                a.name,
                                                                color = Soft,
                                                                fontSize = 14.sp,
                                                                maxLines = 2,
                                                                modifier = Modifier.padding(8.dp),
                                                            )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        })
                    .toTypedArray(),
                // Favourite films and series, each in a row of posters. Hold OK takes one off.
                {
                    Column(verticalArrangement = blockSpacing) {
                        PosterRow(
                            "Favourite movies",
                            favFilms,
                            { "homefilm:" + it.id },
                            { it.name },
                            { it.poster },
                            state,
                            resume,
                            { openFilm(it) },
                            hero = { f ->
                                val about = state.filmAbout[f.id]
                                HomeHero.Plain(f.name, about?.line.orEmpty(), about?.plot.orEmpty(), f.poster)
                            },
                            onHero = { hero.value = it },
                        ) {
                            favourites.toggle(Favourites.key(it, login))
                        }
                    }
                },
                {
                    Column(verticalArrangement = blockSpacing) {
                        PosterRow(
                            "Favourite series",
                            favShows,
                            { "homeshow:" + it.id },
                            { it.name },
                            { it.poster },
                            state,
                            resume,
                            { openShow(it) },
                            hero = { sh -> HomeHero.Plain(sh.name, sh.about.line, sh.about.plot, sh.poster) },
                            onHero = { hero.value = it },
                        ) {
                            favourites.toggle(Favourites.key(it))
                        }
                    }
                },
            )
        if (phone) Column(verticalArrangement = blockSpacing) { rows.forEach { it() } }
        else {
            // Back from something opened in one of the rows: that row is there for the remote to land on.
            val first = remember {
                when (state.resumeKey?.substringBefore(':')) {
                    "home" -> 1
                    "recent" -> 2
                    "carry" -> 3
                    "homefilm",
                    "homeshow" -> rows.size
                    else -> 0
                }
            }
            WholeRows(rows, first, rowSteps, Modifier.fillMaxWidth().weight(1f), peekBelow = 22.dp)
        }
    }
}

/**
 * The top of Home. Phone: the app's name and the time. TV, as on Freely: what the remote is on ([hero], or the channel
 * last watched) in big letters on the left, and the channel last watched still playing on the right. It is on its own
 * so that the remote moving, or the time, leaves the rows below as they are.
 */
@Composable
private fun HomeTop(library: Library, channels: List<ChannelGroup>, hero: State<HomeHero?>) {
    val context = LocalContext.current
    val clock by
        produceState(homeClock()) {
            while (true) {
                delay(10_000)
                value = homeClock()
            }
        }
    if (LocalPhone.current) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                KueLogo(36.dp)
                Text(clock, color = Soft, fontSize = 18.sp)
            }
            Box(
                Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = UiLang.tr(RemotePage.NAME)) {
                    RemotePage.open = true
                },
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(TvSettingIcons.REMOTE, 28.dp, AccentInk, 2f)
            }
        }
        return
    }
    // The banner of what is new on Netflix, Prime Video, iPlayer and the rest, in place of Amazon's. Until it has
    // been fetched (or with no internet): the channel last watched.
    LaunchedEffect(Unit) { Trending.load(context) }
    val slides = Trending.slides
    // 222 tall, with room for the lines of words: the clock and the service share one.
    if (slides.isNotEmpty()) {
        TrendingBanner(slides, clock, Modifier.fillMaxWidth().height(222.dp))
        return
    }
    val last = LastLive.item
    val smallTv = remember(Choices.changes) { Choices.smallTv(context) }
    val lastGroup = remember(library, last) { last?.let { library.liveIndex.playing(it) } }
    val shownHero = hero.value ?: (lastGroup ?: channels.firstOrNull())?.let { HomeHero.OnChannel(it) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                KueLogo(30.dp)
                Spacer(Modifier.width(16.dp))
                Text(clock, color = Soft, fontSize = 16.sp, maxLines = 1)
            }
            Spacer(Modifier.height(10.dp))
            if (shownHero != null) HeroWords(shownHero, library.account)
        }
        if (last != null && smallTv) MiniTv(last, Modifier.width(SIDE_WIDTH))
        else if (shownHero != null) HeroPicture(shownHero, Modifier.width(SIDE_WIDTH))
    }
}

/**
 * What [make] finds: the very same list as the last time when it holds the same things, so lists that come in again
 * give the screen nothing to draw afresh. It looks again when one of [keys] changes.
 */
@Composable
private fun <T> steady(vararg keys: Any?, same: (T, T) -> Boolean, make: () -> List<T>): List<T> {
    val last = remember { ArrayList<List<T>>(1) }
    return remember(*keys) {
        val now = make()
        val before = last.lastOrNull()
        val found =
            if (before != null && before.size == now.size && now.indices.all { same(before[it], now[it]) }) before
            else now
        last.clear()
        last.add(found)
        found
    }
}

/** The way into Home's rows from the tiles above them. */
private class RowSteps {
    var enter: () -> Boolean = { false }
}

/** Whether an app on Home is being moved with the remote. */
internal object HomeMove {
    @Volatile var active = false
}

/** How many rows below the ones in sight are put together, for the remote to go on to. */
private const val ROWS_AHEAD = 2

/**
 * Rows stacked down the screen, shown whole: a row that would be cut off at the bottom is hidden until the remote moves
 * down to it; then the rows move up so it shows in full. Moving up brings rows back.
 *
 * The first row below the whole ones peeks in at the bottom, faded out downwards, so it is plain there are more rows
 * below. It may run [peekBelow] into the space under the rows.
 *
 * Only the [first] rows are put together with the rest of Home, then the others one at a time, as far as [ROWS_AHEAD]
 * beyond those in sight: all of them at once, most of them out of sight, held the remote up whenever Home opened.
 */
@Composable
private fun WholeRows(
    rows: List<@Composable () -> Unit>,
    first: Int,
    steps: RowSteps,
    modifier: Modifier = Modifier,
    peekBelow: Dp = 0.dp,
) {
    var focusedRow by remember { mutableIntStateOf(-1) }
    val top = remember { intArrayOf(0) }
    val density = LocalDensity.current
    val gap = with(density) { 6.dp.roundToPx() }
    val extra = with(density) { peekBelow.roundToPx() }
    // Too little of a row to be worth showing.
    val least = with(density) { 24.dp.roundToPx() }
    // The row peeking in, and how much of it shows (in pixels).
    var peek by remember { mutableStateOf(-1 to 0f) }
    // ▲ ▼ go from row to row in their order. The rows that have moved up sit out of sight behind the section tiles, and
    // by what was nearest the remote went from a row straight to the tiles, past those between.
    val spots = remember(rows.size) { List(rows.size) { FocusRequester() } }
    var made by remember { mutableIntStateOf(first) }
    // How many of those made are below the ones in sight, not counting any with nothing in them.
    var below by remember { mutableIntStateOf(0) }
    // The row the remote is on its way to, when it got there before the row was made.
    var awaited by remember { mutableIntStateOf(-1) }
    LaunchedEffect(made, below, awaited, rows.size) {
        withFrameNanos {}
        if (awaited >= 0 && ((awaited until minOf(made, rows.size)).any { spots[it].take() } || made >= rows.size))
            awaited = -1
        if (made >= rows.size || (below >= ROWS_AHEAD && awaited < 0)) return@LaunchedEffect
        withFrameNanos {}
        made++
    }
    val go: (Int, FocusDirection) -> Boolean = { from, way ->
        val by = if (way == FocusDirection.Up) -1 else 1
        // Rows with nothing in them for the remote are passed over.
        val there = generateSequence(from) { it + by }.takeWhile { it in 0 until made }.any { spots[it].take() }
        if (!there && by > 0 && made < rows.size) awaited = maxOf(from, made)
        there
    }
    steps.enter = { go(top[0], FocusDirection.Down) }
    Layout(
        content = {
            rows.take(made).forEachIndexed { i, row ->
                Box(
                    Modifier.focusRequester(spots[i])
                        .onFocusChanged { if (it.hasFocus) focusedRow = i }
                        // (Not while an app is being moved: then the arrows move the app, not the remote.) From the
                        // last row there is no further down; from the first, up is to the tiles, as usual.
                        .onArrow(Key.DirectionDown) {
                            if (!HomeMove.active) {
                                go(i + 1, FocusDirection.Down)
                                true
                            } else false
                        }
                        .onArrow(Key.DirectionUp) {
                            awaited = -1
                            !HomeMove.active && go(i - 1, FocusDirection.Up)
                        }
                        .focusGroup()
                        // Drawn apart, which the fading needs, only while it is the one peeking in.
                        .graphicsLayer {
                            compositingStrategy =
                                if (peek.first == i) CompositingStrategy.Offscreen else CompositingStrategy.Auto
                        }
                        .drawWithContent {
                            drawContent()
                            val (row, shows) = peek
                            // Its heading clear, then fading away to nothing by the bottom of the screen.
                            if (row == i && shows > 0f)
                                drawRect(
                                    Brush.verticalGradient(
                                        0f to Color.Black,
                                        0.3f to Color.Black.copy(alpha = 0.8f),
                                        1f to Color.Transparent,
                                        startY = 0f,
                                        endY = shows,
                                    ),
                                    blendMode = BlendMode.DstIn,
                                )
                        }
                ) {
                    row()
                }
            }
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val placeables = measurables.map {
            it.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
        }
        val heights = placeables.map { if (it.height > 0) it.height + gap else 0 }
        val room = constraints.maxHeight
        val f = focusedRow
        var t = top[0].coerceIn(0, (placeables.size - 1).coerceAtLeast(0))
        if (f in placeables.indices) {
            if (f < t) t = f
            while (t < f && (t..f).sumOf { heights[it] } - gap > room) t++
        }
        top[0] = t
        // Which row peeks in: the first one below the whole ones, when enough of it would show.
        var nowPeek = -1 to 0f
        var last = t
        run {
            var y = -(0 until t).sumOf { heights[it] }
            placeables.forEachIndexed { i, p ->
                val whole = y >= 0 && y + p.height <= room
                if (!whole && i != t && y >= 0 && nowPeek.first < 0) {
                    val shows = room + extra - y
                    if (shows >= least && p.height > 0) nowPeek = i to shows.toFloat()
                    return@run
                }
                if (p.height > 0) last = maxOf(last, i)
                y += heights[i]
            }
        }
        if (nowPeek != peek) peek = nowPeek
        val further = (maxOf(last, nowPeek.first) + 1 until placeables.size).count { placeables[it].height > 0 }
        if (further != below) below = further
        layout(constraints.maxWidth, room) {
            var y = -(0 until t).sumOf { heights[it] }
            placeables.forEachIndexed { i, p ->
                val whole = y >= 0 && y + p.height <= room
                p.placeWithLayer(0, y) { alpha = if (whole || i == t || i == nowPeek.first) 1f else 0f }
                y += heights[i]
            }
        }
    }
}

/** A row on Home of favourite films or series: their posters; OK plays the film or opens the series. */
@Composable
private fun <T> PosterRow(
    title: String,
    items: List<T>,
    key: (T) -> String,
    name: (T) -> String,
    poster: (T) -> String,
    state: BrowseState,
    resume: FocusRequester,
    onOpen: (T) -> Unit,
    hero: (T) -> HomeHero = { HomeHero.Plain(name(it), "", "", poster(it)) },
    onHero: (HomeHero) -> Unit = {},
    onHold: (T) -> Unit,
) {
    if (items.isEmpty()) return
    val phone = LocalPhone.current
    Heading(title)
    LazyRow(
        Modifier.fillMaxWidth().focusRestorer(),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(if (phone) 12.dp else 16.dp),
    ) {
        itemsIndexed(items, key = { _, it -> key(it) }) { _, item ->
            HomeCard(
                {
                    state.resumeKey = key(item)
                    onOpen(item)
                },
                Modifier.width(if (phone) 110.dp else 76.dp)
                    .then(if (key(item) == state.resumeKey) Modifier.focusRequester(resume) else Modifier),
                2f / 3f,
                name(item),
                null,
                onHold = { onHold(item) },
                onFocus = { onHero(hero(item)) },
            ) {
                if (poster(item).isNotBlank())
                    AsyncImage(
                        model = poster(item),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                else Text(name(item), color = Soft, fontSize = 14.sp, maxLines = 4, modifier = Modifier.padding(8.dp))
            }
        }
    }
}

/**
 * The banner across the top of Home on a TV, in place of Amazon's: what is new on each streaming service, a title at a
 * time, with its picture. It moves on by itself every eight seconds; with the remote on it, ◀ ▶ go back and on, and OK
 * opens it in that service's app.
 */
@Composable
private fun TrendingBanner(slides: List<Trending.Slide>, clock: String, modifier: Modifier) {
    val context = LocalContext.current
    var at by remember { mutableIntStateOf(0) }
    var focused by remember { mutableStateOf(false) }
    var moved by remember { mutableIntStateOf(0) }
    LaunchedEffect(slides.size, moved) {
        while (true) {
            // Long enough for words that scroll to be read to the end.
            delay(12_000)
            at = (at + 1) % slides.size
        }
    }
    val slide = slides[at.coerceIn(0, slides.size - 1)]
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .clip(shape)
            .background(Panel)
            .then(if (focused) Modifier.border(3.dp, Accent, shape) else Modifier)
            .onFocusChanged { focused = it.isFocused }
            .onPreviewKeyEvent { e ->
                if (!focused || (e.key != Key.DirectionLeft && e.key != Key.DirectionRight))
                    return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) {
                    at = (at + if (e.key == Key.DirectionLeft) slides.size - 1 else 1) % slides.size
                    moved++
                }
                true
            }
            .press({ Trending.open(context, slide) }, null)
    ) {
        Crossfade(
            slide,
            animationSpec = tween(KueMotion.BLEND),
            label = "banner",
        ) { s ->
            Box(Modifier.fillMaxSize()) {
                // The picture fills the right two thirds and fades into the panel on its left. Cropped from the top, so
                // heads and the tops of pictures are kept.
                AsyncImage(
                    model = s.picture,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier.fillMaxHeight().fillMaxWidth(0.66f).align(Alignment.CenterEnd),
                )
                Box(
                    Modifier.fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0f to Panel,
                                0.36f to Panel,
                                0.62f to Panel.copy(alpha = 0f),
                            )
                        )
                )
                Column(
                    Modifier.fillMaxHeight()
                        .fillMaxWidth(0.52f)
                        .padding(start = 20.dp, top = 10.dp, bottom = 8.dp, end = 8.dp)
                ) {
                    Row(
                        Modifier.wrapContentWidth(Alignment.Start, unbounded = true),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        KueLogo(24.dp)
                        Spacer(Modifier.width(14.dp))
                        Text(clock, color = Soft, fontSize = 14.sp, maxLines = 1)
                        Spacer(Modifier.width(14.dp))
                        // Whole, never cut short: the line may run on past the words' column, over the dark edge of the
                        // picture.
                        Text(
                            s.what + " · " + s.service,
                            color = AccentInk,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            softWrap = false,
                            style =
                                LocalTextStyle.current.merge(TextStyle(shadow = Shadow(Color.Black, blurRadius = 6f))),
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    // Nothing cut off: a long name takes two lines, and words that don't fit scroll up by themselves.
                    Text(
                        s.title,
                        color = Ink,
                        fontSize = 26.sp,
                        lineHeight = 1.25.em,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // The words take all the room down to the bottom, in whole lines, up to 7, and scroll up by
                    // themselves when there are more.
                    if (s.about.isNotBlank()) {
                        BoxWithConstraints(Modifier.padding(top = 2.dp).weight(1f).fillMaxWidth()) {
                            val line =
                                with(LocalDensity.current) {
                                    (Sizes.here(16.sp) * 1.3f).toDp()
                                }
                            AutoScrollText(
                                s.about,
                                Soft,
                                16.sp,
                                (maxHeight / line).toInt().coerceIn(1, 7),
                                msPerDot = 45,
                            )
                        }
                    } else Spacer(Modifier.weight(1f))
                    if (focused) Text("◀ ▶ more · OK opens the app", color = Soft, fontSize = 14.sp, maxLines = 1)
                }
            }
        }
        // Where this one is among them: a dot for each, along the bottom right.
        Row(
            Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            slides.indices.forEach { i ->
                Box(
                    Modifier.size(if (i == at) 7.dp else 5.dp)
                        .clip(RoundedCornerShape(50))
                        .background(if (i == at) Accent else Ink.copy(alpha = 0.5f))
                )
            }
        }
    }
}

/**
 * What the big space at the top of Home tells about: a channel (what is on it), or a film, series or thing to carry on.
 */
internal sealed interface HomeHero {
    class OnChannel(val group: ChannelGroup) : HomeHero

    class Plain(val title: String, val line: String, val about: String, val picture: String) : HomeHero
}

/** The words at the top of Home: a channel's name, what is on now in big letters, its times and what it is about. */
@Composable
private fun HeroWords(hero: HomeHero, account: Account?) {
    var kicker = ""
    var title = ""
    var line = ""
    var about = ""
    when (hero) {
        is HomeHero.OnChannel -> {
            val g = hero.group
            val guide = guideFor(account, g.versions[g.start].channel.id, g.guideName)
            val at = System.currentTimeMillis()
            val onNow = guide?.firstOrNull { it.startMs <= at && it.stopMs > at }
            val clock = remember { SimpleDateFormat("HH:mm", Locale.getDefault()) }
            kicker = g.shownName
            title = onNow?.title?.ifBlank { null } ?: g.name
            line =
                if (onNow == null) ""
                else "Now · " + clock.format(Date(onNow.startMs)) + " to " + clock.format(Date(onNow.stopMs))
            about = onNow?.description.orEmpty()
        }
        is HomeHero.Plain -> {
            title = hero.title
            line = hero.line
            about = hero.about
        }
    }
    Column(Modifier.fillMaxWidth()) {
        if (kicker.isNotBlank() && kicker != title)
            Text(
                kicker,
                color = Soft,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        Text(
            title,
            color = Ink,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (line.isNotBlank())
            Text(
                line,
                color = AccentInk,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp),
            )
        if (about.isNotBlank())
            Text(
                about,
                color = Soft,
                fontSize = 16.sp,
                lineHeight = 1.25.em,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
    }
}

/** With the small TV turned off: the picture of what the remote is on, top right of Home. */
@Composable
private fun HeroPicture(hero: HomeHero, modifier: Modifier) {
    val picture =
        when (hero) {
            is HomeHero.OnChannel -> hero.group.logo
            is HomeHero.Plain -> hero.picture
        }
    Box(
        modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Panel),
        contentAlignment = Alignment.Center,
    ) {
        if (picture.isNotBlank())
            AsyncImage(
                model = picture,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(if (hero is HomeHero.OnChannel) 24.dp else 0.dp),
            )
    }
}

/**
 * A picture on Home with its name under it, as on Freely. The remote on it: a yellow edge round the picture, which
 * grows a little, and the name turns yellow. [bar] is how far through, when there is one to show.
 */
@Composable
private fun HomeCard(
    onClick: () -> Unit,
    modifier: Modifier,
    ratio: Float,
    title: String,
    below: String?,
    onHold: (() -> Unit)? = null,
    onFocus: () -> Unit = {},
    bar: Float? = null,
    /** A colour fill in place of the plain grey, for cards with words rather than a picture. */
    fill: Brush? = null,
    picture: @Composable BoxScope.() -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(12.dp)
    Column(
        modifier
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocus()
            }
            .press(onClick, onHold)
    ) {
        Box(
            with(KueMotion) { Modifier.fillMaxWidth().aspectRatio(ratio).lifts(focused) }
                .clip(shape)
                // The same Kue box as the tiles.
                .then(
                    if (fill != null) Modifier.background(fill)
                    else Modifier.background(Brush.verticalGradient(listOf(Looks.nowCell, Panel)))
                )
                .then(
                    if (focused) Modifier.border(3.dp, Accent, shape)
                    else if (fill == null) Modifier.border(1.dp, Soft.copy(alpha = 0.45f), shape) else Modifier
                ),
            contentAlignment = Alignment.Center,
        ) {
            picture()
        }
        if (bar != null) {
            Box(
                Modifier.padding(top = 4.dp)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Looks.faint2, RoundedCornerShape(2.dp))
            ) {
                Box(Modifier.fillMaxWidth(bar).fillMaxHeight().background(Accent, RoundedCornerShape(2.dp)))
            }
        }
        val phone = LocalPhone.current
        Text(
            title,
            color = if (focused) AccentInk else Ink,
            fontSize = if (phone) 15.sp else 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        )
        if (below != null)
            Text(
                below,
                color = Soft,
                fontSize = if (phone) 13.sp else 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth(),
            )
    }
}

/** How long until a picture is asked for again when nobody answered. */
private const val PICTURE_AGAIN_MS = 20_000L

/**
 * What a channel is showing now, in a Home card: the programme's picture with the channel's logo in the corner. The
 * logo fills the card until there is one, and for programmes with none, such as the news.
 */
@Composable
private fun BoxScope.OnNowPicture(channel: ChannelGroup, onNow: Programme?) {
    val title = onNow?.title.orEmpty()
    val minutes = if (onNow == null) 0 else (onNow.stopMs - onNow.startMs) / 60_000
    val picture by
        produceState(CatchUpApps.onNowPicture(title), title) {
            value = CatchUpApps.onNowPicture(title)
            // Asked again while nobody answers: a TV just switched on is often ahead of its internet.
            while (title.isNotBlank() && value.isEmpty()) {
                val found =
                    withContext(Dispatchers.IO) {
                        runCatching { CatchUpApps.onNowPicture(channel.name, title, minutes) }.getOrNull()
                    }
                if (found != null) {
                    value = found
                    break
                }
                delay(PICTURE_AGAIN_MS)
            }
        }
    var there by remember(picture) { mutableStateOf(false) }
    if (!there) {
        if (channel.logo.isNotBlank())
            AsyncImage(
                model = channel.logo,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(14.dp),
            )
        else Text(channel.name, color = Soft, fontSize = 16.sp, maxLines = 2, modifier = Modifier.padding(8.dp))
    }
    if (picture.isNotEmpty())
        AsyncImage(
            model = picture,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onSuccess = { there = true },
        )
    if (there && channel.logo.isNotBlank())
        AsyncImage(
            model = channel.logo,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier =
                Modifier.align(Alignment.BottomStart)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .padding(4.dp)
                    .size(width = 40.dp, height = 24.dp),
        )
}

/**
 * A film or series to show at the side: its name, poster and details; [catalogue] is its kind and number in the film
 * index, to ask for details missing.
 */
internal class InfoCard(
    val name: String,
    val poster: String,
    val about: About,
    val catalogue: Pair<String, String>? = null,
    /** "movie" or "series", so details missing from where it came from can be looked up by its name. */
    val kind: String? = null,
    /** Where it can be watched: your provider, the catalogues, the streaming apps. */
    val places: List<String> = emptyList(),
)

internal fun barClock(): String = SimpleDateFormat("HH:mm", Locale.UK).format(Date())

private fun homeClock(): String = SimpleDateFormat("EEEE d MMMM · HH:mm", Locale.UK).format(Date())

/**
 * The colour blends for Home's "Live in their own apps" cards, from KueTV's motion colours: sky blue, turf green and
 * gold, each running corner to corner, with the colour its words are drawn in.
 */
private val CARD_FILLS: List<Pair<Brush, Color>> =
    listOf(
        Brush.linearGradient(listOf(Color(0xFF2B7FD6), Color(0xFF5AB0FF))) to Color.White,
        Brush.linearGradient(listOf(Color(0xFF0C9F5F), Color(0xFF2FCF86))) to Color.White,
        Brush.linearGradient(listOf(Color(0xFF2B7FD6), Color(0xFF2FCF86))) to Color.White,
        Brush.linearGradient(listOf(Color(0xFFC98A00), Color(0xFFFFC53D))) to Color(0xFF1A1300),
        Brush.linearGradient(listOf(Color(0xFF0C9F5F), Color(0xFF5AB0FF))) to Color.White,
    )

/** A tile on Home: dark until the remote lands on it, then yellow and a little bigger. */
@Composable
private fun Tile(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onHold: (() -> Unit)? = null,
    /** A colour of its own in place of the plain box; the remote gives it a yellow edge. */
    tone: Tone? = null,
    /** The room left at each side of what is in it. */
    side: Dp = 12.dp,
    content: @Composable ColumnScope.(focused: Boolean) -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    Column(
        with(KueMotion) { modifier.lifts(focused) }
            .clip(RoundedCornerShape(16.dp))
            .focusRing(focused, RoundedCornerShape(16.dp))
            // The Kue box: a fade from the raised shade (#263A63 in the Kue blue look, as in KueSounds) down to the
            // panel, with the thin edge. Yellow when the remote is on it.
            .then(
                if (tone != null)
                    Modifier.background(tone.fill)
                        .then(
                            if (focused) Modifier.border(4.dp, Accent, RoundedCornerShape(16.dp))
                            else Modifier.border(1.dp, Color.White.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
                        )
                else if (focused) Modifier.background(Accent)
                else
                    Modifier.background(Brush.verticalGradient(listOf(Looks.nowCell, Panel)))
                        .border(1.dp, Soft.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
            )
            .onFocusChanged { focused = it.isFocused }
            .press(onClick, onHold)
            .padding(horizontal = side, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        content(focused)
    }
}

// Live TV picture

/**
 * Beside the Live TV list on a TV: the channel the remote is on, playing in the top right, and what is on it
 * underneath. It changes channel once the remote has stayed on a row for a moment, so running down the list doesn't
 * open a connection for every row passed. It plays the channel's lightest version. OK on the row opens the channel full
 * screen.
 */
@Composable
internal fun LivePreview(on: ChannelGroup?, account: Account?, modifier: Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PreviewPicture(on, Modifier.fillMaxWidth())
        // What is on follows the remote straight away; only the picture waits, to save connections.
        if (on != null) ProgrammeDetails(on, account, Modifier.fillMaxWidth().weight(1f))
    }
}

/** The small picture: the channel last watched, still playing. It doesn't follow the remote down the list. */
@Composable
internal fun PreviewPicture(on: ChannelGroup?, modifier: Modifier) {
    // The channel being watched keeps playing here: moving along the list only changes the details beside it.
    val item = LastLive.item
    if (item != null) {
        MiniTv(item, modifier)
    } else {
        Box(
            modifier.aspectRatio(16f / 9f).background(Panel, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Text("OK on a channel to watch it.", color = Soft, fontSize = 18.sp, modifier = Modifier.padding(16.dp))
        }
    }
}

/** Settings rows, on the TV: make KueTV its home screen, or give the TV's own back. */
@Composable
internal fun TvHomeRows(context: Context) {
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(TvHome.isOn(context)) }
    var meant by remember { mutableStateOf(TvHome.wanted(context)) }
    var busy by remember { mutableStateOf("") }
    var outcome by remember { mutableStateOf("") }
    fun go(want: Boolean) {
        if (busy.isNotEmpty()) return
        busy = if (want) "Making KueTV the home screen…" else "Giving back the TV's home screen…"
        outcome = ""
        scope.launch {
            outcome = withContext(Dispatchers.IO) { TvHome.set(context, want) { step -> scope.launch { busy = step } } }
            busy = ""
            on = TvHome.isOn(context)
            meant = TvHome.wanted(context)
        }
    }
    FocusRow(
        busy.ifEmpty { if (on) "Give back the TV's own home screen" else "Make KueTV the TV's home screen" },
        { go(!on) },
        look = Look.OTHER,
        below = if (on) "Turn off before removing KueTV" else "Needs USB debugging on",
    )
    // The TV has its own home screen again, and KueTV hasn't been able to take its place back.
    if (meant && !on && busy.isEmpty())
        FocusRow(
            "Keep the TV's own home screen",
            {
                TvHome.leaveIt(context)
                meant = false
            },
            look = Look.OTHER,
        )
    if (outcome.isNotEmpty()) Note(outcome)
}
