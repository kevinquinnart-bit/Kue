// v2026.12.31
package art.kquinn.kuetv

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Nobody can agree what to watch: each says yes or no to the same dozen films in turn, without seeing what the others
 * said, and the ones everybody would watch are shown. The dealing and the counting are plain Kotlin.
 */
object Together {
    const val HAND = 12

    /** How long there is to watch: the most minutes, and how it is said. */
    enum class Room(val words: String, val most: Int) {
        ANY("Any length", 0),
        SHORT("Up to 1 h 30", 90),
        USUAL("Up to 2 h", 120),
    }

    private fun plain(name: String) = name.lowercase().replace(Regex("[^a-z0-9]+"), "")

    /**
     * [count] films to choose from out of [from]: none of them watched or named before in this sitting, the better
     * rated likelier but not certain, and the same film in two qualities only once.
     */
    fun deal(from: List<Film>, count: Int, random: Random, not: Set<String> = emptySet(), watched: (Film) -> Boolean = { false }): List<Film> =
        from
            .filter { it.name.isNotBlank() && it.id !in not && !watched(it) }
            .distinctBy { plain(it.name) }
            .map { it to random.nextDouble() + (if (it.rating > 0f) it.rating else 6f) / 16 }
            .sortedByDescending { it.second }
            .take(count)
            .map { it.first }

    /**
     * The [count] to ask about when there is only so long: none known to be longer than [most] minutes (0: any
     * length), those whose length is known before those that don't say.
     */
    fun fits(dealt: List<Film>, minutes: Map<String, Int>, most: Int, count: Int): List<Film> {
        if (most <= 0) return dealt.take(count)
        val (known, not) = dealt.partition { (minutes[it.id] ?: 0) > 0 }
        return (known.filter { minutes.getValue(it.id) <= most } + not).take(count)
    }

    /** What came of it: the films everybody said yes to, or, when there are none, those with the most. */
    class Result(val all: Boolean, val films: List<Film>)

    /** [votes]: for each person, the films they said yes to. */
    fun count(dealt: List<Film>, votes: List<Set<String>>): Result {
        val yes = dealt.associateWith { f -> votes.count { f.id in it } }
        val best = yes.filterValues { it == votes.size && it > 0 }.keys
        if (best.isNotEmpty()) return Result(true, best.sortedByDescending { it.rating })
        val most = yes.values.maxOrNull() ?: 0
        return Result(false, if (most == 0) emptyList() else yes.filterValues { it == most }.keys.sortedByDescending { it.rating })
    }

    /** "Ends at 22:14" for a film of [minutes] begun now, or "". */
    fun ends(minutes: Int, now: Long): String = if (minutes < 20) "" else "Ends at " + SimpleDateFormat("HH:mm", Locale.UK).format(Date(now + minutes * 60_000L))

    /** How far they have got, kept while a film's own page is looked at. */
    class Round {
        val people = mutableIntStateOf(2)
        val room = mutableStateOf(Room.ANY)
        val asked = mutableStateOf(emptySet<String>())
        val dealt = mutableStateOf<List<Film>?>(null)
        val votes = mutableStateOf<List<Set<String>>>(emptyList())
        val who = mutableIntStateOf(0)
        val ready = mutableStateOf(false)
        val at = mutableIntStateOf(0)
    }

    @Composable
    internal fun Page(films: List<Film>, state: BrowseState, account: Account?, context: Context, modifier: Modifier, onOpen: (Film) -> Unit, onClose: () -> Unit) {
        val round = state.round
        var people by round.people
        var room by round.room
        var asked by round.asked
        var dealt by round.dealt
        var votes by round.votes
        var who by round.who
        var ready by round.ready
        var at by round.at
        var finding by remember { mutableStateOf(false) }
        val scope = rememberCoroutineScope()
        val first = remember { FocusRequester() }
        BackHandler(onBack = onClose)
        LaunchedEffect(dealt == null, who, ready, at) {
            withFrameNanos {}
            withFrameNanos {}
            runCatching { first.requestFocus() }
        }
        fun begin() {
            if (finding) return
            finding = true
            scope.launch {
                val many =
                    withContext(Dispatchers.IO) {
                        deal(films, if (room.most > 0) HAND * 3 else HAND, Random(System.nanoTime()), asked) {
                            it.url.isNotBlank() && Watched.isWatched(context, it.url)
                        }
                    }
                if (room.most > 0 && account != null) {
                    // Their lengths are asked for a few at a time: a provider turns away too many at once.
                    val few = Semaphore(4)
                    coroutineScope {
                        many
                            .filter { it.id !in state.filmAbout && !it.id.startsWith(Catalogue.PREFIX) }
                            .map { f ->
                                async(Dispatchers.IO) {
                                    few.withPermit { f.id to runCatching { Provider.filmAbout(account, f.id) }.getOrNull() }
                                }
                            }
                            .awaitAll()
                            .forEach { (id, about) -> if (about != null) state.filmAbout[id] = about }
                    }
                }
                val new = fits(many, many.associate { it.id to (state.filmAbout[it.id]?.minutes ?: 0) }, room.most, HAND)
                dealt = new
                asked = asked + new.map { it.id }
                votes = List(people) { emptySet() }
                who = 0
                at = 0
                ready = people == 1
                finding = false
            }
        }
        fun say(yes: Boolean) {
            val f = dealt?.getOrNull(at) ?: return
            if (yes) votes = votes.mapIndexed { i, v -> if (i == who) v + f.id else v }
            if (at < dealt!!.size - 1) at++
            else {
                who++
                at = 0
                ready = false
            }
        }
        val hand = dealt
        Column(modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HeroButton(KueSettings.Icons.BACK, null, onClose)
                Text("Choose together", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
            }
            when {
                hand == null -> {
                    Note("Each of you says yes or no to the same $HAND films from this list, without the others seeing. Then KueTV shows what you'd all watch.")
                    Text("How many of you?", color = Soft, fontSize = 18.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (n in 1..5) KindChip(n.toString(), people == n) { people = n } }
                    Text("How long have you got?", color = Soft, fontSize = 18.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { for (r in Room.entries) KindChip(r.words, room == r) { room = r } }
                    if (films.size < 4) Note("There aren't enough films in this list. Choose another one first.")
                    else HeroButton(KueSettings.Icons.PLAY, if (finding && room.most > 0) "Finding films that fit" else "Begin", { begin() }, Modifier.focusRequester(first), main = true)
                }
                hand.isEmpty() -> {
                    Note("There is nothing left in this list that you haven't seen or been asked about.")
                    HeroButton(KueSettings.Icons.BACK, "Back to the films", onClose, Modifier.focusRequester(first), main = true)
                }
                who < people && !ready -> {
                    Text(if (who == 0) "First, number 1" else "Now number " + (who + 1), color = Ink, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                    Note(if (who == 0) "Everybody else, look away." else "Take the remote, or the phone. Nobody sees what you say.")
                    HeroButton(KueSettings.Icons.PLAY, "I'm ready", { ready = true }, Modifier.focusRequester(first), main = true)
                }
                who < people -> {
                    val f = hand[at]
                    val about by
                        produceState(state.filmAbout[f.id], f.id) {
                            if (value != null || account == null || f.id.startsWith(Catalogue.PREFIX)) return@produceState
                            value = withContext(Dispatchers.IO) { runCatching { Provider.filmAbout(account, f.id) }.getOrDefault(About()) }.also { state.filmAbout[f.id] = it }
                        }
                    val minutes = about?.minutes ?: 0
                    val picture by produceState(f.poster, f.id) { if (value.isBlank()) value = withContext(Dispatchers.IO) { PosterLookup.poster("movie", f.name) } }
                    val poster: @Composable (Modifier) -> Unit = { m ->
                        Box(m.aspectRatio(2f / 3f, matchHeightConstraintsFirst = true).clip(RoundedCornerShape(12.dp)).background(Panel)) {
                            if (picture.isNotBlank()) AsyncImage(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                        }
                    }
                    val name: @Composable () -> Unit = {
                        Text((at + 1).toString() + " of " + hand.size, color = Soft, fontSize = 16.sp)
                        Text(f.name, color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        val line = listOf(about?.genre.orEmpty(), if (f.rating > 0f) String.format(Locale.UK, "%.1f", f.rating) else "", if (minutes > 0) (minutes / 60).toString() + " h " + minutes % 60 + " min" else "", ends(minutes, System.currentTimeMillis())).filter { it.isNotBlank() }
                        if (line.isNotEmpty()) Text(line.joinToString(" · "), color = Soft, fontSize = 16.sp)
                    }
                    val answers: @Composable () -> Unit = {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            HeroButton(KueSettings.Icons.TICK, "Yes", { say(true) }, Modifier.focusRequester(first), main = true)
                            HeroButton(KueSettings.Icons.CROSS, "No", { say(false) }, worded = true)
                        }
                    }
                    if (LocalPhone.current) {
                        // The answers stay in one place under the thumb, however long the words above them are.
                        Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            poster(Modifier.height(260.dp))
                            name()
                            Text(about?.plot.orEmpty(), color = Ink, fontSize = 16.sp)
                        }
                        answers()
                        Spacer(Modifier.height(12.dp))
                    } else
                        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            poster(Modifier.fillMaxHeight(0.96f))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                name()
                                answers()
                                Text(about?.plot.orEmpty(), color = Ink, fontSize = 16.sp, maxLines = 9, overflow = TextOverflow.Ellipsis)
                            }
                        }
                }
                else -> {
                    val r = count(hand, votes)
                    Text(if (r.films.isEmpty()) "Nothing for anybody" else if (people == 1) "What you'd watch" else if (r.all) "You'd all watch " + (if (r.films.size == 1) "this" else "these") else "Nothing for everybody. These came nearest", color = Ink, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                    if (r.films.isNotEmpty())
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) { items(r.films, key = { it.id }) { f -> Poster(f.name, f.poster, { onOpen(f) }, Modifier.width(150.dp).then(if (f == r.films.first()) Modifier.focusRequester(first) else Modifier), rating = f.rating, lookup = "movie") } }
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        HeroButton(KueSettings.Icons.PLAY, "Another $HAND", { begin() }, if (r.films.isEmpty()) Modifier.focusRequester(first) else Modifier, main = r.films.isEmpty(), worded = true)
                        HeroButton(KueSettings.Icons.BACK, "All films", onClose, worded = true)
                    }
                }
            }
        }
    }
}

/**
 * Where the remote was last touched, for whoever drops off in front of a film: opened again, it can go back to there, in
 * whichever episode that was.
 */
object Nod {
    data class Spot(val key: String, val name: String, val ms: Long, val at: Long)

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(Profiles.scoped(c, "nod"), Context.MODE_PRIVATE)

    /** A button pressed, or the picture touched, [ms] into [key]. */
    fun touched(c: Context, key: String, name: String, ms: Long, now: Long = System.currentTimeMillis()) {
        if (key.isEmpty()) return
        prefs(c).edit().putString("spot", listOf(now, ms, key.replace('\n', ' '), name.replace('\n', ' ')).joinToString("\n")).apply()
    }

    fun last(c: Context): Spot? = prefs(c).getString("spot", null)?.let { read(it) }

    fun read(text: String): Spot? {
        val p = text.split('\n')
        return if (p.size != 4) null else Spot(p[2], p[3], p[1].toLongOrNull() ?: return null, p[0].toLongOrNull() ?: return null)
    }

    /**
     * Whether to offer [spot] when something is carried on with at [placeMs] of [key]: it played on for a good while
     * after the last touch, in the same film or later in the same list ([keys]), and that was no longer ago than
     * yesterday.
     */
    fun offer(spot: Spot?, key: String, placeMs: Long, keys: List<String>, now: Long): Boolean {
        // The first minute is what starting from the beginning is for.
        if (spot == null || spot.ms < 60_000 || now - spot.at > 36 * 3_600_000L) return false
        if (spot.key == key) return placeMs - spot.ms > ASLEEP
        val then = keys.indexOf(spot.key)
        return then >= 0 && then < keys.indexOf(key)
    }

    /** Whether [key], [length] long, played to its very end with nothing pressed for the last good while of it. */
    fun ranOut(spot: Spot, key: String, length: Long, now: Long): Boolean =
        spot.ms >= 60_000 && spot.key == key && now - spot.at < 36 * 3_600_000L && length - spot.ms > ASLEEP

    /** This long with nothing pressed, and someone may well have been asleep. */
    private const val ASLEEP = 25 * 60_000L
}
