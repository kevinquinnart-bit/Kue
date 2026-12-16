package art.kquinn.kuesounds

// v2026.12.12: no box buttons on a phone (Kevin, 12 December 2026).

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay

/** Drawn icons for KueSounds' newer parts, in the same 24-square line style as KueSettings.Icons. */
object MoreIcons {
    /**
     * The second More sign: three dots across, on rows, covers and section headings. A page's own menu, at its top, keeps
     * the three dots down (KueSettings.Icons.MORE). Kevin, 16 December 2026: "a primary and secondary more icon".
     */
    const val MORE_ACROSS = "M4.6 12a1.4 1.4 0 1 1 2.8 0 1.4 1.4 0 0 1-2.8 0zM10.6 12a1.4 1.4 0 1 1 2.8 0 1.4 1.4 0 0 1-2.8 0zM16.6 12a1.4 1.4 0 1 1 2.8 0 1.4 1.4 0 0 1-2.8 0z"

    /** Scissors, for making a clip (13 December 2026). */
    const val SCISSORS = "M6 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM8.1 7.6L20 18M8.1 16.4L20 6"
    /** A tree: round crown, trunk and two branches, for Forest (Kevin's mixer mock-up, 13 December 2026). */
    const val TREE = "M12 3.5a4.5 4.5 0 0 1 4.3 3.2A3.8 3.8 0 0 1 16 14H8a3.8 3.8 0 0 1-.3-7.3A4.5 4.5 0 0 1 12 3.5zM12 21v-9M12 16.5l-2.5-2.5M12 15l2.5-2.5M8.5 21h7"
    /** A desk fan: the round guard, three blades round the middle and its stand (mixer mock-up). */
    const val FAN = "M5 10a7 7 0 1 0 14 0a7 7 0 1 0-14 0M12 10c-.5-3 1.5-4.5 3-3.5s.5 3-3 3.5zM12 10c2.6 1.5 2.3 4 .6 4.5s-2.6-1.5-.6-4.5zM12 10c-2.5 1.6-4.6.3-4.3-1.5s2.8-1.7 4.3 1.5zM12 17v3.5M8.5 21h7"
    /** A singing bowl with its striker, and the ring of its sound (mixer mock-up). */
    const val BOWL = "M3.5 12h17a8.5 8.5 0 0 1-17 0zM9 20.5h6M13.5 10.5l6-7M2.5 7c1-1 1-2.5 0-3.5M21.5 13c1 1 1 2.5 0 3.5"
    const val BOOK = "M12 6.5C10 5 7 4.5 3.5 5v13c3.5-.5 6.5 0 8.5 1.5 2-1.5 5-2 8.5-1.5V5c-3.5-.5-6.5 0-8.5 1.5zM12 6.5v13"
    const val CHART = "M4 20h16M7 20v-6M12 20V7M17 20v-10"
    const val MOON = "M19 14.5A7.5 7.5 0 0 1 9.5 5a7.5 7.5 0 1 0 9.5 9.5zM17 3.5v3M15.5 5h3"
    const val LEAF = "M5 19c0-8 5-13 14-14-1 9-6 14-14 14zM5 19l7-7"
    const val WAVES = "M3 9c2-2 4-2 6 0s4 2 6 0 4-2 6 0M3 15c2-2 4-2 6 0s4 2 6 0 4-2 6 0"
    const val FOCUS = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 12.6v-1.2"
    const val LOTUS = "M12 19c-4 0-8-2-9-6 3 0 6 1 9 6zM12 19c4 0 8-2 9-6-3 0-6 1-9 6zM12 19c-2.5-3-2.5-9 0-13 2.5 4 2.5 10 0 13z"
    const val ALARM = "M12 21a7.5 7.5 0 1 0 0-15 7.5 7.5 0 0 0 0 15zM12 10v3.8l2.5 2M4 6.5l3-2.5M20 6.5l-3-2.5"
    const val CAR = "M4 16v-4l2.2-5h11.6L20 12v4zM4 12h16M6 16v3h2.5v-3M15.5 16v3H18v-3M7.5 14h1M15.5 14h1"
    const val FIND_WORDS = "M4 5h12M4 9.5h8M4 14h4M15 19a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7zM17.6 17.6L21 21"
    const val HEADPHONES = "M4 15v-3a8 8 0 0 1 16 0v3M4 15h3.5v5H4zM16.5 15H20v5h-3.5z"
    const val BOOKMARK = "M7 4h10v16l-5-4-5 4z"
    const val HISTORY = "M4 12a8 8 0 1 0 2.4-5.7M4 4v4h4M12 8v4.5l3 2"
    const val DOWNLOAD = "M12 4v11M7.5 10.5L12 15l4.5-4.5M5 20h14"
    const val SPEED = "M4.5 16a8 8 0 1 1 15 0M12 15l4-5M12 15.5v.01"
    const val CHAPTERS = "M4 6h2M9 6h11M4 12h2M9 12h11M4 18h2M9 18h11"
    const val TEXT = "M4 19L9 5l5 14M6 14h6M15 19l3-8 3 8M16 17h4"
    const val READ_ALOUD = "M4 9h4l5-4v14l-5-4H4zM16.5 9a4 4 0 0 1 0 6M19 6.5a7.5 7.5 0 0 1 0 11"
    const val SUN = "M12 16.5a4.5 4.5 0 1 0 0-9 4.5 4.5 0 0 0 0 9zM12 2.5v2M12 19.5v2M2.5 12h2M19.5 12h2M5.3 5.3l1.4 1.4M17.3 17.3l1.4 1.4M5.3 18.7l1.4-1.4M17.3 6.7l1.4-1.4"
    const val BELL = "M6 17V11a6 6 0 0 1 12 0v6l1.5 2h-15zM10 21h4"
    const val RAIN = "M7 14a4 4 0 0 1-.5-8A5.5 5.5 0 0 1 17 6.5a3.8 3.8 0 0 1 .5 7.5zM8 17l-1 3M12 17l-1 3M16 17l-1 3"
    const val FIRE = "M12 21c-3.6 0-6-2.4-6-5.6 0-3.2 2.5-4.6 3.4-8.4 1.9 1.4 2.4 3 2.4 4.5 1-.6 1.6-1.6 1.8-3 2 1.6 2.4 4.3 2.4 6.9 0 3.2-2.4 5.6-6 5.6z"
    const val WIND = "M3 8h11a2.5 2.5 0 1 0-2.5-2.5M3 12h15a2.5 2.5 0 1 1-2.5 2.5M3 16h8a2.5 2.5 0 1 1-2.5 2.5"
    const val BIRD = "M4 13c3 0 5-2 6-5 1.5 3 4 4.5 7 4.5l3-2-1 3c-1.5 3.5-5 5.5-9 5.5H6zM15 9.5h.01"
    const val FOLDER = "M3 6h6l2 2h10v11H3z"
    /** Where music is kept online: a cloud. */
    const val CLOUD = "M7 18.5a4 4 0 0 1-.6-8A5.5 5.5 0 0 1 17 9a4.2 4.2 0 0 1 .5 9.5z"
    /** Discover on the welcome screen: a compass. */
    const val COMPASS = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM15.8 8.2l-2.1 5.5-5.5 2.1 2.1-5.5z"
    /** Experience on the welcome screen: a four-point sparkle and a small one. */
    const val SPARKLE = "M11 3.5l1.9 5.1 5.1 1.9-5.1 1.9-1.9 5.1-1.9-5.1L4 10.5l5.1-1.9zM18 15l.8 2.2 2.2.8-2.2.8L18 21l-.8-2.2-2.2-.8 2.2-.8z"
    const val NOISE = "M3 12h2l1.5-5 2 10 2-12 2 14 2-11 2 8 1.5-4H21"
}

/**
 * KueSounds' front page (Kevin, 30 November 2026, from his mock-up): a "carry on" card that swipes between what is
 * playing, a podcast part-heard and the last song played, then the app in three parts. Listen: music, albums, playlists,
 * radio, podcasts and books. Discover: naming a song, finding songs by their words, what you play most, Spotify and
 * YouTube. Experience: sleep and relaxing sounds, the sound profiles and the other sound tools. Settings last.
 */
object Front {
    /**
     * One box on the front page: its icon, name, the line under it, and where it goes. [art] is what it shows behind
     * its words: covers from your own music, a show's or a book's picture (Kevin's mock-up, 30 November 2026). With
     * none, the box is drawn in the Kue colours with its icon large behind the words.
     */
    class Spot(val name: String, val icon: String, val line: String, val warn: Boolean = false, val art: List<Any> = emptyList(), val go: () -> Unit)

    /** One card in Recently played: a song, an episode or a book, what it is ([tag], with its icon), and when it was played. */
    class Recent(val art: Any?, val title: String, val below: String, val tagIcon: String, val tag: String, val at: Long, val play: () -> Unit)

    private val look get() = Ui.look

    /**
     * The front page, phone first (Kevin, 6 December 2026, from his draft): the carry-on card large at the top, a row of
     * small pills for the parts of KueSounds (not big boxes), then rows that scroll sideways, two and a half covers
     * showing so it is plain they scroll: what you played lately, mixes made from your music, and sounds to relax to.
     * The tools used now and then (Name that song, Car mode, Wake-up music and the rest) are in the ⋮ at the top.
     */
    @Composable
    fun Page(pills: List<Spot>, recent: List<Recent>, mixes: List<Smart.Mix>, relax: List<Spot>, go: (Screen) -> Unit) {
        val since = remember { System.currentTimeMillis() }
        // Relax and unwind stays in view at the foot of the page while the rest scrolls above it (Kevin, 13 December
        // 2026: "keep in view thru scroll").
        Column(Modifier.fillMaxSize()) {
        Column(
            // A fresh scroll each time, so coming back from a song, mix or sound lands at the top (Kevin, 7 December 2026:
            // closing what was opened from these rows "should return to home at the top"); room at the bottom so the last
            // row's boxes are never under anything.
            Modifier.fillMaxWidth().weight(1f).verticalScroll(remember { androidx.compose.foundation.ScrollState(0) }).padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Not signed in to anything: where to bring music in from, first thing (Kevin, 1 December 2026).
            if (!Ui.signedIn) Box(Modifier.padding(horizontal = 16.dp)) { Ui.AddMusic() }
            Box(with(Motion) { Modifier.arriving(0, since) }) { CarryOn(go) }
            Pills(pills, since)
            if (recent.isNotEmpty()) {
                Box(with(Motion) { Modifier.arriving(2, since) }.padding(horizontal = 16.dp)) { Heading("Recently played", "Pick up where you left off") }
                CoverRow(recent.size, since) { i, w ->
                    val r = recent[i]
                    Cover(r.art, r.title, r.below, w, r.tagIcon, tag = r.tag, onClick = r.play)
                }
            }
            if (mixes.isNotEmpty()) {
                Box(with(Motion) { Modifier.arriving(4, since) }.padding(horizontal = 16.dp)) { Heading("Made from your music", "Mixes from what you play") }
                CoverRow(mixes.size, since) { i, w ->
                    val m = mixes[i]
                    Cover(m.songs.firstNotNullOfOrNull { Scanner.coverOf(it) }, m.name, m.below, w, KueSettings.Icons.PLAYLIST, tag = "Mix") {
                        Playing.play(m.songs, 0, shuffled = true)
                        go(Screen.NowPlaying)
                    }
                }
            }
        }
            // The four ways to relax side by side, none hidden off the edge (the spec's Home picture), held in view under
            // the scrolling rows.
            // Kept short so Recently played shows whole above it (Kevin, 13 December 2026: the cards were cut off under
            // it): the heading on one line, and each box the sign and its name, the name shrinking to fit on one line.
            if (relax.isNotEmpty()) Column(Modifier.fillMaxWidth().background(K.Page).padding(bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(1.dp).background(K.Edge))
                Row(with(Motion) { Modifier.arriving(6, since) }.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Ui.Words("Relax and unwind", 15, bold = true, modifier = Modifier.weight(1f))
                    Ui.Words("See all", 13, K.Accent, bold = true, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = "See all: Relax and unwind") { go(Screen.Relax("relax")) }.padding(horizontal = 6.dp))
                }
                Row(with(Motion) { Modifier.arriving(7, since) }.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (sp in relax) Column(
                        Modifier.weight(1f).height(54.dp).then(with(KueSettings) { Modifier.kueBox(look, 14.dp) })
                            .clickable(onClickLabel = sp.name, onClick = sp.go).padding(horizontal = 4.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    ) {
                        KueSettings.Icon(sp.icon, 22.dp, K.KueBlue, SongIcons.lineFor(sp.icon, 1.8f))
                        // One line, shrinking to fit ("Meditatio / n" split over two lines before).
                        androidx.compose.foundation.text.BasicText(
                            Ui.noEmoji(sp.name), maxLines = 1, softWrap = false,
                            style = androidx.compose.ui.text.TextStyle(color = K.Ink, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 12.sp),
                        )
                    }
                }
            }
        }
    }

    /**
     * A heading on the front page as in the spec's Home picture (9 December 2026): the name in bold, a short line under
     * it in grey, and "See all" in yellow on the right when there is more to see.
     */
    @Composable
    private fun Heading(title: String, below: String, more: String = "", onMore: () -> Unit = {}) {
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Ui.Words(title, 17, bold = true)
                Ui.Words(below, 12, K.Soft)
            }
            if (more.isNotEmpty()) Ui.Words(more, 14, K.Accent, bold = true, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClickLabel = more + ": " + title, onClick = onMore).padding(horizontal = 6.dp, vertical = 4.dp))
        }
    }

    /** The parts of KueSounds as small pills in one row that scrolls sideways: an icon, the name and how many. */
    @Composable
    private fun Pills(pills: List<Spot>, since: Long) {
        androidx.compose.foundation.lazy.LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(pills.size) { i ->
                val sp = pills[i]
                // The first, Music, filled yellow as in the spec's Home picture (9 December 2026).
                val first = i == 0
                Row(
                    with(Motion) { Modifier.arriving(1 + i, since) }.clip(CircleShape).background(if (first) K.Accent else K.Raised).border(1.dp, if (first) K.Accent else K.Edge, CircleShape)
                        .clickable(onClickLabel = sp.name, onClick = sp.go).padding(start = 12.dp, end = 14.dp, top = 9.dp, bottom = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(sp.icon, 18.dp, if (first) K.Page else if (sp.warn) K.Accent else K.KueBlue, SongIcons.lineFor(sp.icon, 2f))
                    Spacer(Modifier.width(8.dp))
                    Ui.Words(sp.name, 14, if (first) K.Page else K.Ink, bold = true)
                    if (sp.line.isNotEmpty()) { Spacer(Modifier.width(6.dp)); Ui.Words(sp.line, 13, if (first) K.Page else K.Soft) }
                }
            }
        }
    }

    /** A row of [n] cards that scrolls sideways, each two-fifths of the width, so two and a half show. */
    @Composable
    private fun CoverRow(n: Int, since: Long, card: @Composable (Int, Dp) -> Unit) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val w = (maxWidth - 32.dp - 16.dp) / 2.5f
            androidx.compose.foundation.lazy.LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(n) { i -> Box(with(Motion) { Modifier.arriving(3 + i, since) }) { card(i, w) } }
            }
        }
    }

    /** One card: the cover square, the name in bold and the line under it. [short] cards have no picture, just the icon. */
    @Composable
    private fun Cover(art: Any?, title: String, below: String, w: Dp, icon: String, short: Boolean = false, tag: String = "", onClick: () -> Unit) {
        Column(
            Modifier.width(w).clip(RoundedCornerShape(14.dp)).background(K.Panel).border(1.dp, K.Edge, RoundedCornerShape(14.dp)).clickable(onClickLabel = title, onClick = onClick),
        ) {
            Box(Modifier.fillMaxWidth().aspectRatio(if (short) 1.6f else 1f).background(K.Raised), contentAlignment = Alignment.Center) {
                if (art != null) AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else KueSettings.Icon(icon, if (short) 34.dp else 44.dp, K.KueBlue, SongIcons.lineFor(icon, 1.8f))
                // The play button in the cover's bottom right corner, a ring round it (the spec's Home picture).
                if (!short) Box(
                    Modifier.align(Alignment.BottomEnd).padding(8.dp).size(34.dp).clip(CircleShape).background(K.Page.copy(alpha = 0.7f)).border(1.dp, K.Ink.copy(alpha = 0.6f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { Sign(Glyph.PLAY, 14.dp, K.Ink) }
            }
            // One height for every card in the row (Kevin, 13 December 2026: "fix height"): the name has room for two
            // lines and a long one shrinks to fit them rather than being cut; the line under it shrinks to one line.
            Column(Modifier.fillMaxWidth().height(76.dp).padding(horizontal = 10.dp, vertical = 5.dp)) {
                androidx.compose.foundation.text.BasicText(
                    Ui.noEmoji(title), modifier = Modifier.fillMaxWidth().height(30.dp), maxLines = 2,
                    style = androidx.compose.ui.text.TextStyle(color = K.Ink, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold, lineHeight = 1.2.em),
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 12.sp),
                )
                if (below.isNotEmpty()) androidx.compose.foundation.text.BasicText(
                    Ui.noEmoji(below), modifier = Modifier.fillMaxWidth(), maxLines = 1, softWrap = false,
                    style = androidx.compose.ui.text.TextStyle(color = K.Soft, fontFamily = K.Poppins),
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 11.sp),
                )
                // What it is: Song, Podcast, Audiobook, Mix, with its icon.
                if (tag.isNotEmpty()) Row(Modifier.padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.Icon(icon, 13.dp, if (icon == KueSettings.Icons.MUSIC || icon == KueSettings.Icons.PLAYLIST) K.Accent else K.KueBlue, SongIcons.lineFor(icon, 2f))
                    Spacer(Modifier.width(5.dp))
                    Ui.Words(tag, 11, K.Soft)
                }
            }
        }
    }

    /**
     * The bar along the bottom belongs to the part you are in (Kevin, 7 December 2026: "if you are in podcasts the
     * selections should only be about podcasts so you would exit to home to go to music"): in Music, Music's own parts;
     * in Podcasts, the podcast lists; on the front page and elsewhere, no bar. [area] is the part, [at] what is showing,
     * [want] what was tapped.
     */
    object Nav {
        /** Whether the bar is on screen, so menus stop above it. */
        var bar by mutableStateOf(false)
        var area by mutableStateOf("")
        var at by mutableStateOf("")
        var want by mutableStateOf<String?>(null)
    }

    /** The bar's places for each part: (what it asks for, its name, its icon). */
    private fun places(area: String): List<Triple<String, String, String>> = when (area) {
        "music" -> listOf(
            Triple("tab:SONGS", "Songs", KueSettings.Icons.MUSIC), Triple("tab:ALBUMS", "Albums", SongIcons.ALBUM),
            Triple("tab:ARTISTS", "Artists", KueSettings.Icons.PERSON), Triple("tab:PLAYLISTS", "Playlists", KueSettings.Icons.PLAYLIST),
            Triple("tab:FAVOURITES", "Favourites", KueSettings.Icons.STAR),
        )
        "podcasts" -> listOf(
            Triple("pod:shows", "Shows", KueSettings.Icons.PODCAST), Triple("pod:inbox", "Inbox", MoreIcons.BELL), Triple("pod:unplayed", "Unplayed", KueSettings.Icons.BOX),
            Triple("pod:upnext", "Up next", KueSettings.Icons.PLAYLIST), Triple("pod:downloaded", "Downloaded", KueSettings.Icons.PHONE),
        )
        else -> emptyList()
    }

    /** The music parts on the bar, so the row of parts at the top of Music leaves them out. */
    val barParts = setOf(Tab.SONGS, Tab.ALBUMS, Tab.ARTISTS, Tab.PLAYLISTS, Tab.FAVOURITES)

    /** The bar along the bottom for the part showing: the one showing lit in yellow, with a line under it that slides. */
    @Composable
    fun BottomBar() {
        val places = places(Nav.area)
        if (places.isEmpty()) return
        val at = places.indexOfFirst { it.first == Nav.at }
        val slide by androidx.compose.animation.core.animateFloatAsState(at.coerceAtLeast(0).toFloat(), androidx.compose.animation.core.spring(dampingRatio = 0.8f, stiffness = 400f), label = "barLine")
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().background(K.Panel).border(1.dp, K.Edge)) {
            val each = maxWidth / places.size
            Row(Modifier.fillMaxWidth().height(60.dp)) {
                for ((i, p) in places.withIndex()) {
                    val on = i == at
                    Column(
                        Modifier.weight(1f).fillMaxHeight().clickable(onClickLabel = p.second) { Nav.want = p.first },
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
                    ) {
                        KueSettings.Icon(p.third, 22.dp, if (on) K.Accent else K.Soft, SongIcons.lineFor(p.third, 2f))
                        Spacer(Modifier.height(3.dp))
                        // Shrinks to fit its fifth of the bar rather than being cut ("Unplaye", "Downlo" at the largest
                        // text, seen in the screen pictures, 9 December 2026).
                        androidx.compose.foundation.text.BasicText(
                            p.second, maxLines = 1, softWrap = false,
                            style = androidx.compose.ui.text.TextStyle(color = if (on) K.Accent else K.Soft, fontSize = 12.sp, fontFamily = K.Poppins, fontWeight = if (on) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal),
                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 7.sp, maxFontSize = 12.sp),
                        )
                    }
                }
            }
            if (at >= 0) Box(Modifier.offset(x = each * slide + each * 0.2f).width(each * 0.6f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(K.Accent))
        }
    }

    /** Boxes [most] to a row, or two when three would squeeze their words; a last one left over takes the whole row. */
    @Composable
    fun Boxes(spots: List<Spot>, most: Int = 2) {
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = androidx.compose.ui.platform.LocalDensity.current.fontScale
            val across = if (most >= 3 && (maxWidth - 20.dp) / 3 >= 104.dp * scale) 3 else 2
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val full = spots.size - spots.size % across
                for (row in spots.take(full).chunked(across)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { for (sp in row) Tile(sp, if (across == 3) 124.dp else 118.dp, Modifier.weight(1f)) }
                }
                val left = spots.drop(full)
                if (left.size == 1) WideBox(left[0])
                else if (left.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) { for (sp in left) Tile(sp, 118.dp, Modifier.weight(1f)) }
            }
        }
    }

    @Composable
    private fun IconSquare(icon: String, size: Dp = 42.dp) {
        Box(Modifier.size(size).clip(RoundedCornerShape(12.dp)).background(K.Page.copy(alpha = 0.55f)), contentAlignment = Alignment.Center) {
            KueSettings.Icon(icon, size * 0.55f, K.Accent, SongIcons.lineFor(icon, 2f))
        }
    }

    /**
     * What a box shows behind its words. Three or more covers: fanned out on the right, as a stack of records. One:
     * the picture fills the box. None: the box's own icon, large and faint, in the corner.
     */
    @Composable
    private fun Backdrop(sp: Spot) {
        when {
            sp.art.size >= 3 -> Box(Modifier.fillMaxSize()) {
                for ((i, a) in sp.art.take(3).withIndex().reversed()) {
                    AsyncImage(
                        model = a, contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp + (i * 4).dp, end = 6.dp + (i * 16).dp).size(58.dp - (i * 6).dp)
                            .graphicsLayer { rotationZ = 8f - i * 7f; alpha = 1f - i * 0.18f }
                            .clip(RoundedCornerShape(8.dp)).border(1.dp, K.Ink.copy(alpha = 0.25f), RoundedCornerShape(8.dp)),
                    )
                }
            }
            sp.art.isNotEmpty() -> AsyncImage(model = sp.art[0], contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
                Box(Modifier.padding(top = 6.dp, end = 4.dp)) { KueSettings.Icon(sp.icon, 64.dp, K.KueBlue.copy(alpha = 0.20f), SongIcons.lineFor(sp.icon, 1.6f)) }
            }
        }
        // Dark from the bottom, so the words over the picture stay easy to read.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, K.Page.copy(alpha = 0.55f), K.Page.copy(alpha = 0.92f)))))
    }

    @Composable
    private fun Tile(sp: Spot, height: Dp, modifier: Modifier) {
        Box(modifier.height(height).then(with(KueSettings) { Modifier.kueBox(look) }).clickable(onClickLabel = sp.name, onClick = sp.go)) {
            Backdrop(sp)
            // The name always the same way down under the icon, so the names in a row line up whatever the line under
            // them; it was held to the foot, and a two-line line pushed its name higher than its neighbour's (Kevin, 1
            // December 2026: "these look unaligned").
            Column(Modifier.fillMaxSize().padding(10.dp)) {
                IconSquare(sp.icon, 34.dp)
                Spacer(Modifier.height(8.dp))
                Ui.Words(sp.name, 15, bold = true)
                Ui.Words(sp.line, 12, if (sp.warn) K.Accent else K.Soft, lines = 2)
            }
        }
    }

    @Composable
    fun WideBox(sp: Spot) {
        Box(Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueBox(look) }).clickable(onClickLabel = sp.name, onClick = sp.go)) {
            // A wide box with pictures shows them on its right, behind a fade, as the mock-up's Books row does.
            if (sp.art.isNotEmpty()) Row(Modifier.matchParentSize(), horizontalArrangement = Arrangement.End) {
                for (a in sp.art.take(3)) AsyncImage(model = a, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxHeight().aspectRatio(0.72f))
            }
            if (sp.art.isNotEmpty()) Box(Modifier.matchParentSize().background(Brush.horizontalGradient(0f to K.Panel, 0.45f to K.Panel, 1f to K.Panel.copy(alpha = 0.35f))))
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                IconSquare(sp.icon)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Ui.Words(sp.name, 17, bold = true)
                    Ui.Words(sp.line, 12, if (sp.warn) K.Accent else K.Soft, lines = 2)
                }
                KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2f)
            }
        }
    }

    /** One card of the carry-on strip. */
    private class Card(
        val label: String, val title: String, val below: String, val art: Any?, val progress: () -> Float, val icon: String,
        /** The yellow button on the card, where it does something other than a tap on the card: play or pause, play the album. */
        val play: (() -> Unit)? = null, val playGlyph: Glyph = Glyph.PLAY,
        /** What is playing now: back and on buttons either side of the play button, and the times under the bar. */
        val now: Boolean = false,
        val go: () -> Unit,
    )

    /**
     * The card at the top, turning by itself every 7 seconds: what is playing now, books and podcasts part-heard, the
     * last song played, a new episode, the newest album, a mix, and late at night something to sleep to. With nothing at
     * all, a welcome.
     */
    @Composable
    fun CarryOn(go: (Screen) -> Unit) {
        var tick by remember { mutableLongStateOf(0L) }
        LaunchedEffect(Unit) { while (true) { delay(1000); tick++ } }
        val cards = ArrayList<Card>()
        @Suppress("UNUSED_VARIABLE") val t = tick
        if (Playing.active) {
            cards += Card(if (Playing.isPlaying) "Playing now" else "Paused", Playing.title, Playing.artist, Playing.cover, {
                if (Playing.durationMs > 0) (Playing.positionMs().toFloat() / Playing.durationMs).coerceIn(0f, 1f) else 0f
            }, KueSettings.Icons.MUSIC, play = { Playing.toggle() }, playGlyph = if (Playing.isPlaying) Glyph.PAUSE else Glyph.PLAY, now = true) { go(Screen.NowPlaying) }
        }
        for (b in Books.inProgress().take(2)) {
            if (Playing.currentId.startsWith(Books.PREFIX + b.id)) continue
            cards += Card("Carry on reading or listening", b.title, b.author.ifEmpty { if (b.audio) "Audiobook" else "Book" }, Books.coverOf(b), { Books.progress(b) }, MoreIcons.BOOK) { go(Screen.BookPage(b.id)) }
        }
        val episodes = remember(Podcasts.episodes) { Podcasts.inProgress().take(2) }
        for (e in episodes) {
            if (Playing.currentId == e.id || Playing.currentId == "pod:" + e.id) continue
            val show = Podcasts.showOf(e)
            cards += Card("Carry on listening", e.title, show?.title.orEmpty(), e.art.ifEmpty { show?.art.orEmpty() }.ifEmpty { null }, {
                if (e.durationSec > 0) (Podcasts.position(e.id) / 1000f / e.durationSec).coerceIn(0f, 1f) else 0f
            }, KueSettings.Icons.PODCAST) { Playing.playEpisodes(episodes, episodes.indexOf(e)) }
        }
        if (!Playing.active) {
            val last = remember(Scanner.data) { Stats.lastPlayed() }
            if (last != null) cards += Card("Last played", last.title, last.artist, Scanner.coverOf(last), { 0f }, KueSettings.Icons.MUSIC) {
                Playing.play(listOf(last), 0)
                go(Screen.NowPlaying)
            }
        }
        // A new episode of a show you follow, out in the last week and not started (Kevin, 30 November 2026: "more
        // things that could go in there").
        val fresh = remember(Podcasts.episodes) {
            val week = System.currentTimeMillis() - 7L * 86_400_000
            Podcasts.latest(30).firstOrNull { it.published >= week && !Podcasts.isPlayed(it.id) && Podcasts.position(it.id) == 0L && it !in episodes }
        }
        if (fresh != null && Playing.currentId != "pod:" + fresh.id) {
            val show = Podcasts.showOf(fresh)
            cards += Card("New episode", fresh.title, show?.title.orEmpty(), fresh.art.ifEmpty { show?.art.orEmpty() }.ifEmpty { null }, { 0f }, KueSettings.Icons.PODCAST) {
                Playing.playEpisodes(listOf(fresh), 0)
                go(Screen.NowPlaying)
            }
        }
        // The album added to your Drive last.
        val newest = remember(Scanner.view) { Scanner.view.albums.maxByOrNull { al -> al.tracks.maxOfOrNull { it.modified }.orEmpty() } }
        if (newest != null) cards += Card("New in your music", newest.title, newest.artist, Scanner.artFor(newest), { 0f }, SongIcons.ALBUM, play = {
            Playing.play(newest.tracks, 0)
            go(Screen.NowPlaying)
        }) { go(Screen.AlbumPage(newest.key)) }
        // A mix made from your music: songs you loved and haven't heard for a while, else your most played, else a decade.
        val mix by androidx.compose.runtime.produceState<Smart.Mix?>(null, Scanner.view.songs.size) {
            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                runCatching {
                    val all = Smart.mixes(Scanner.view.songs, Scanner.data, Sync.favouriteIds())
                    all.firstOrNull { it.name == "Not heard for a while" } ?: all.firstOrNull { it.name == "Most played" } ?: all.firstOrNull { it.name.endsWith("s") && it.name.first().isDigit() }
                }.getOrNull()
            }
        }
        mix?.let { m ->
            cards += Card("A mix for you", m.name, m.below, m.songs.firstNotNullOfOrNull { Scanner.coverOf(it) }, { 0f }, KueSettings.Icons.PLAYLIST) {
                Playing.play(m.songs, 0, shuffled = true)
                go(Screen.NowPlaying)
            }
        }
        // Late in the evening, and nothing playing: something to fall asleep to.
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        if (!Playing.isPlaying && (hour >= 21 || hour < 4)) cards += Card("Wind down", "Sounds to fall asleep to", "Rain, sea, fan and more, with a timer", null, { 0f }, MoreIcons.MOON) { go(Screen.Relax("sleep")) }
        if (cards.isEmpty()) {
            Welcome()
            return
        }
        val pager = androidx.compose.foundation.pager.rememberPagerState { cards.size }
        // Turns to the next card every 7 seconds; a swipe or a touch starts the wait again (Kevin, 30 November 2026:
        // "should the carry on listening slides auto rotate").
        val held by pager.interactionSource.collectIsDraggedAsState()
        // Waits on the page it has come to rest on, not the one it is passing: keyed on the page it was passing, the
        // turn stopped itself halfway (that page changes mid-turn, which cancelled the turn) and left the card off
        // centre for 7 seconds (Kevin, 1 December 2026: "not fully centred").
        LaunchedEffect(pager.settledPage, cards.size, held) {
            if (held || cards.size < 2) return@LaunchedEffect
            delay(7_000)
            if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.settledPage + 1) % cards.size)
        }
        // Whatever stops a turn part-way (the cards changing, a touch), it finishes on the nearest card, centred.
        // Watched as a stream, not as keys: keyed on "is it moving", its own finishing turn would cancel itself.
        LaunchedEffect(pager) {
            androidx.compose.runtime.snapshotFlow { pager.isScrollInProgress || held }.collect { busy ->
                if (!busy && kotlin.math.abs(pager.currentPageOffsetFraction) > 0.001f) pager.animateScrollToPage(pager.currentPage)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // The card in front, with the ones either side just showing and set back a little (Kevin's mock-up, 30 November
            // 2026); the yellow button plays.
            androidx.compose.foundation.pager.HorizontalPager(
                pager, pageSpacing = 10.dp, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp),
            ) { i ->
                val c = cards.getOrNull(i) ?: return@HorizontalPager
                val away = kotlin.math.abs((pager.currentPage - i) + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                // Every card the same size (Kevin, 9 December 2026: "I don't want the boxes flexing to different sizes"):
                // the cover stretched across the whole card behind, darkened so the words read, and the words on top.
                // A long name gets smaller until it fits rather than growing the card or being cut short.
                Box(
                    Modifier.fillMaxWidth().height(212.dp).graphicsLayer { scaleY = 1f - away * 0.08f; alpha = 1f - away * 0.35f }
                        .then(with(KueSettings) { Modifier.kueHero(look) })
                        .clickable(onClickLabel = c.title, onClick = c.go),
                ) {
                    if (c.art != null) AsyncImage(model = c.art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
                        KueSettings.Icon(c.icon, 150.dp, K.KueBlue.copy(alpha = 0.18f), SongIcons.lineFor(c.icon, 1.2f))
                    }
                    Box(
                        Modifier.fillMaxSize().background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                0f to Color.Black.copy(alpha = if (c.art != null) 0.55f else 0f),
                                0.45f to Color.Black.copy(alpha = if (c.art != null) 0.55f else 0f),
                                1f to Color.Black.copy(alpha = if (c.art != null) 0.85f else 0f),
                            ),
                        ),
                    )
                    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Ui.Words(c.label, 15, bold = true, modifier = Modifier.weight(1f))
                            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Accent, 2.2f)
                        }
                        androidx.compose.foundation.text.BasicText(
                            c.title, modifier = Modifier.fillMaxWidth().weight(1f),
                            style = androidx.compose.ui.text.TextStyle(color = Color.White, fontFamily = K.Poppins, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, lineHeight = 1.15.em),
                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = 21.sp),
                        )
                        if (c.below.isNotEmpty()) androidx.compose.foundation.text.BasicText(
                            c.below, maxLines = 1, softWrap = false, modifier = Modifier.fillMaxWidth(),
                            style = androidx.compose.ui.text.TextStyle(color = Color.White.copy(alpha = 0.78f), fontFamily = K.Poppins),
                            autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = 13.sp),
                        )
                        val f = c.progress()
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                if (f > 0f || c.now) Progress(f, colour = K.Accent)
                                if (c.now && Playing.durationMs > 0) Row {
                                    Ui.Words(clock(Playing.positionMs()), 11, Color.White.copy(alpha = 0.78f), modifier = Modifier.weight(1f))
                                    Ui.Words(clock(Playing.durationMs), 11, Color.White.copy(alpha = 0.78f))
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            val tap = c.play ?: c.go
                            if (c.now) Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Previous") { Playing.previous() }, contentAlignment = Alignment.Center) {
                                Sign(Glyph.PREVIOUS, 20.dp, Color.White)
                            }
                            Box(
                                Modifier.size(50.dp).clip(CircleShape).background(K.Accent).clickable(onClickLabel = if (c.playGlyph == Glyph.PAUSE) "Pause" else "Play", onClick = tap),
                                contentAlignment = Alignment.Center,
                            ) { Sign(c.playGlyph, 23.dp, K.Page) }
                            if (c.now) Box(Modifier.size(40.dp).clip(CircleShape).clickable(onClickLabel = "Next") { Playing.next() }, contentAlignment = Alignment.Center) {
                                Sign(Glyph.NEXT, 20.dp, Color.White)
                            }
                        }
                    }
                }
            }
            if (cards.size > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                for (i in cards.indices) {
                    val on = i == pager.currentPage
                    Box(Modifier.padding(horizontal = 3.dp).size(width = if (on) 18.dp else 7.dp, height = 7.dp).clip(CircleShape).background(if (on) K.KueBlue else K.Soft.copy(alpha = 0.4f)))
                }
            }
        }
    }

    /** How far through: a thin bar on a dark track, cyan unless [colour] says otherwise. */
    @Composable
    fun Progress(f: Float, modifier: Modifier = Modifier, colour: Color = K.KueBlue) {
        Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(K.Page.copy(alpha = 0.6f))) {
            Box(Modifier.fillMaxWidth(f.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(colour))
        }
    }

    private fun clock(ms: Long): String {
        val sec = (ms / 1000).coerceAtLeast(0)
        return if (sec >= 3600) String.format("%d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60) else String.format("%d:%02d", sec / 60, sec % 60)
    }

    @Composable
    private fun Welcome() {
        Row(
            Modifier.fillMaxWidth().height(132.dp).then(with(KueSettings) { Modifier.kueHero(look) }).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Ui.Words("Your music,", 22, bold = true)
                Ui.Words("your way", 22, bold = true)
                Ui.Words("Listen · Discover · Experience", 13, K.Soft)
            }
            KueSettings.Icon(MoreIcons.HEADPHONES, 72.dp, K.Accent, 1.6f)
        }
    }

    /**
     * The top of a section's page: the header box with the back arrow, its icon, name and what is in it, and the cross.
     */
    @Composable
    fun SectionTop(icon: String, title: String, line: String, back: () -> Unit, header: Boolean = true, right: (@Composable () -> Unit)? = null, extra: @Composable () -> Unit = {}) {
        // The one Kue page header (Kevin, 6 December 2026: "the headers are all over the place"): the big box with its
        // icon is gone; the name sits in the middle with its line under it, buttons on the right, all one pull area.
        Ui.PageTop(title, line, back) { extra(); right?.invoke() }
    }

    /** The header box alone: big icon, name, and the line under it. */
    @Composable
    fun Header(icon: String, title: String, line: String) {
        Row(
            Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueHero(look) }).padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(icon, 40.dp, K.Accent, SongIcons.lineFor(icon, 2f))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(title, 19, bold = true)
                if (line.isNotEmpty()) Ui.Words(line, 13, K.Soft)
            }
        }
    }

    /**
     * A row that goes somewhere (Kevin's mock-up: "Recently played ›"): icon, words, chevron. No box round it (Kevin, 12
     * December 2026: no boxes round rows on a phone).
     */
    @Composable
    fun LinkRow(icon: String, title: String, below: String = "", tint: Color = K.Accent, onClick: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClickLabel = title, onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(icon, 24.dp, tint, SongIcons.lineFor(icon, 2f))
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Ui.Words(title, 16, bold = true)
                if (below.isNotEmpty()) Ui.Words(below, 12, K.Soft)
            }
            KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Soft, 2f)
        }
    }

    /** A search box for the newer pages: a magnifier, the words typed, a cross to clear; Search on the keyboard runs it. */
    @Composable
    fun Field(text: String, hint: String, onChange: (String) -> Unit, onSearch: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(14.dp)).background(K.Panel)
                .border(1.dp, K.Edge, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft, 2f)
            Spacer(Modifier.width(10.dp))
            Box(Modifier.weight(1f)) {
                if (text.isEmpty()) Ui.Words(hint, 15, K.Soft)
                androidx.compose.foundation.text.BasicTextField(
                    value = text, onValueChange = onChange, singleLine = true,
                    textStyle = androidx.compose.ui.text.TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(K.Accent),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onSearch = { onSearch() }),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (text.isNotEmpty()) Box(Modifier.size(36.dp).clickable(onClickLabel = "Clear") { onChange(""); onSearch() }, contentAlignment = Alignment.Center) {
                KueSettings.Icon(KueSettings.Icons.CROSS, 16.dp, K.Soft, 2f)
            }
            Box(Modifier.size(36.dp).clickable(onClickLabel = "Search", onClick = onSearch), contentAlignment = Alignment.Center) {
                KueSettings.Icon(KueSettings.Icons.CHEVRON, 16.dp, K.Accent, 2.2f)
            }
        }
    }
}
