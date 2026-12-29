// v2026.12.24
package art.kquinn.kuesounds

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The three questions and the mix they make (see [Moods]). A page like any other, with the round signs of Home's foot.
 */
object MoodUi {
    // Kept here, not on the page, so coming back from the player finds the mix still there.
    private var feel by mutableStateOf<Moods.Choice?>(null)
    private var doing by mutableStateOf<Moods.Choice?>(null)
    private var kind by mutableStateOf<String?>(null)
    private var asked by mutableStateOf(false)
    private var mix by mutableStateOf<List<Track>?>(null)

    /** Back to the first question; called wherever the page is opened from. */
    fun fresh() {
        feel = null
        doing = null
        kind = null
        asked = false
        mix = null
    }

    /** Signs drawn for the answers that had none: a heart, a bolt, a dumbbell and a pot. */
    private const val HEART = "M12 20S4.5 15.4 4.5 10A4.2 4.2 0 0 1 12 7.4 4.2 4.2 0 0 1 19.5 10C19.5 15.4 12 20 12 20z"
    private const val BOLT = "M13.5 3L6 13.5h5L10.5 21 18 10.5h-5z"
    private const val WEIGHTS = "M7 7.5v9M4 10v4M17 7.5v9M20 10v4M7 12h10"
    private const val POT =
        "M5 11h14v5.5a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3zM2.8 13H5M19 13h2.2M9.5 8c0-1.6 1.2-1.6 1.2-3.2M13.5 8c0-1.6 1.2-1.6 1.2-3.2"

    private fun signOf(name: String): String =
        when (name) {
            "Happy" -> MoreIcons.SUN
            "Chilled" -> MoreIcons.LEAF
            "Full of energy" -> BOLT
            "Low" -> MoreIcons.RAIN
            "Focused" -> MoreIcons.FOCUS
            "Romantic" -> HEART
            "Nothing special" -> KueSettings.Icons.HOME
            "Relaxing" -> SongIcons.RELAX
            "Working" -> KueSettings.Icons.DOCUMENT
            "Working out" -> WEIGHTS
            "Driving" -> MoreIcons.CAR
            "Party" -> MoreIcons.SPARKLE
            "Cooking" -> POT
            "Going to sleep" -> MoreIcons.MOON
            else -> KueSettings.Icons.MUSIC
        }

    /** An answer to show: its name, its sign, and for a genre the cover of one of its albums. */
    private class Answer(val name: String, val sign: String, val art: Any? = null)

    @Composable
    fun Page(back: () -> Unit, go: (Screen) -> Unit) {
        // The library's commonest genres, for question 3, each with a cover from it.
        val kinds by
            produceState(emptyList<Answer>(), Scanner.data) {
                value =
                    withContext(Dispatchers.Default) {
                        val d = Scanner.data
                        val used = HashSet<Any>()
                        d.tracks
                            .groupBy { Library.genreOf(it, d).trim() }
                            .filterKeys { it.isNotEmpty() }
                            .entries
                            .groupBy { it.key.lowercase() }
                            .values
                            .map { same -> same.first().key to same.flatMap { it.value } }
                            .sortedByDescending { it.second.size }
                            .take(8)
                            .map { (name, songs) ->
                                val art =
                                    songs
                                        .asSequence()
                                        .distinctBy { it.album }
                                        .mapNotNull { Scanner.coverOf(it) }
                                        .firstOrNull { used.add(it) }
                                Answer(name, KueSettings.Icons.MUSIC, art)
                            }
                    }
            }
        LaunchedEffect(asked, mix == null) {
            val f = feel
            val w = doing
            if (asked && mix == null && f != null && w != null)
                mix =
                    withContext(Dispatchers.Default) {
                        val d = Scanner.data
                        Moods.make(
                            d.tracks,
                            f,
                            w,
                            kind,
                            { Library.genreOf(it, d) },
                            { Sound.heardName(it) },
                            Sync.favouriteIds(),
                            { Smart.playsOf(it).first },
                        )
                    }
        }
        val step = if (feel == null) 0 else if (doing == null) 1 else if (!asked) 2 else 3
        val stepBack = {
            when (step) {
                1 -> feel = null
                2 -> doing = null
                else -> {
                    asked = false
                    kind = null
                    mix = null
                }
            }
        }
        // The phone's Back goes to the question before, then off the page.
        BackHandler(enabled = step > 0) { stepBack() }
        // The questions swap over (the motion library's no. 3).
        val (shown, moving) = Motion.swapping(step)
        Column(Modifier.fillMaxSize()) {
            Ui.TopBack(back)
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(
                    moving
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    key(shown) {
                        when (shown) {
                            0 -> {
                                Question("How do you feel?")
                                Signs(Moods.feelings.map { Answer(it.name, signOf(it.name)) }) {
                                    feel = Moods.feelings[it]
                                }
                            }
                            1 -> {
                                Question("What are you doing?")
                                Signs(Moods.doings.map { Answer(it.name, signOf(it.name)) }) {
                                    doing = Moods.doings[it]
                                }
                            }
                            2 -> {
                                Question("What kind of music?")
                                Signs(listOf(Answer("Anything", KueSettings.Icons.SHUFFLE)) + kinds) {
                                    kind = if (it == 0) null else kinds[it - 1].name
                                    asked = true
                                }
                            }
                            else -> Made(go)
                        }
                    }
                }
            }
            // Where you are: three dots, the one at hand long and light blue, as under Home's cards. Back beside them.
            Box(
                Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (step > 0)
                    Box(Modifier.align(if (step == 3) Alignment.Center else Alignment.CenterStart)) {
                        Quiet(if (step == 3) "Start again" else "Back") { if (step == 3) fresh() else stepBack() }
                    }
                if (step < 3)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        repeat(3) {
                            Box(
                                Modifier.size(width = if (it == step) 20.dp else 7.dp, height = 7.dp)
                                    .clip(CircleShape)
                                    .background(if (it == step) K.KueBlue else K.Soft.copy(alpha = 0.4f))
                            )
                        }
                    }
            }
        }
    }

    @Composable
    private fun Question(words: String) =
        Ui.Words(words, 24, bold = true, centre = true, modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp))

    /** The answers as round signs, three to a row; a short last row sits in the middle. */
    @Composable
    private fun Signs(answers: List<Answer>, pick: (Int) -> Unit) {
        Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
            answers.chunked(3).forEachIndexed { r, row ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                    row.forEachIndexed { c, a ->
                        val i = r * 3 + c
                        Box(Modifier.width(108.dp)) {
                            Front.RoundSign(a.name, a.sign, i, circle = 72.dp, words = 13, wait = 40L, art = a.art) {
                                pick(i)
                            }
                        }
                    }
                }
            }
        }
    }

    /** The mix: covers from it, its name, a big round Play, and keep it or try others. */
    @Composable
    private fun Made(go: (Screen) -> Unit) {
        val f = feel ?: return
        val w = doing ?: return
        val songs = mix
        if (songs == null) {
            Motion.ThinkingDots()
            return
        }
        if (songs.isEmpty()) {
            Question("No songs fit")
            Ui.Words(
                if (kind != null) "Try Anything for the kind of music."
                else "Your songs need their genres first. Fix songs fills them in.",
                15,
                K.Soft,
                centre = true,
                modifier = Modifier.fillMaxWidth(),
            )
            return
        }
        // Three covers from it, fanned, the first in front.
        val covers = songs.asSequence().mapNotNull { Scanner.coverOf(it) }.distinct().take(3).toList()
        if (covers.isNotEmpty())
            Box(Modifier.height(190.dp).fillMaxWidth(), contentAlignment = Alignment.Center) {
                for (i in covers.indices.reversed()) {
                    val side =
                        when (i) {
                            0 -> 0
                            1 -> -1
                            else -> 1
                        }
                    AsyncImage(
                        model = covers[i],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier.offset(x = (side * 76).dp)
                                .size(if (i == 0) 170.dp else 128.dp)
                                .clip(RoundedCornerShape(16.dp)),
                    )
                }
            }
        val name = Moods.nameOf(f, w, kind)
        val mins = songs.sumOf { it.durationMs } / 60_000
        Ui.Words(name, 20, bold = true, centre = true, modifier = Modifier.fillMaxWidth().padding(top = 16.dp))
        Ui.Words(
            songs.size.toString() +
                " songs · " +
                (if (mins >= 60) (mins / 60).toString() + " hr " + (mins % 60) + " min" else "$mins min"),
            13,
            K.Soft,
            centre = true,
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
        )
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(96.dp)) {
                Front.RoundSign("Save", KueSettings.Icons.PLAYLIST, 1, circle = 52.dp, words = 13, wait = 40L) {
                    val made = Playlists.create(name, songs.map { it.id })
                    go(Screen.PlaylistPage(made.id))
                }
            }
            Box(
                Modifier.size(76.dp).clip(CircleShape).background(K.Accent).clickable(onClickLabel = "Play the mix") {
                    Playing.play(songs, 0)
                    go(Screen.NowPlaying)
                },
                contentAlignment = Alignment.Center,
            ) {
                Sign(Glyph.PLAY, 32.dp, K.Page)
            }
            Box(Modifier.width(96.dp)) {
                Front.RoundSign("Others", KueSettings.Icons.REFRESH, 2, circle = 52.dp, words = 13, wait = 40L) {
                    mix = null
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    @Composable
    private fun Quiet(label: String, onClick: () -> Unit) {
        Box(
            Modifier.heightIn(min = 44.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClickLabel = label, onClick = onClick)
                .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Ui.Words(label, 15, K.Soft)
        }
    }
}
