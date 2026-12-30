// v2026.12.24
package art.kquinn.kuesounds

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Most played: your top songs, artists and genres, this week, this month or all time. */
object StatsUi {
    private val look
        get() = Ui.look

    @Composable
    fun Page(back: () -> Unit, go: (Screen) -> Unit) {
        var span by rememberSaveable { mutableStateOf("All time") }
        var part by rememberSaveable { mutableStateOf("Songs") }
        val tracks = Scanner.view.songs
        val since =
            when (span) {
                "7 days" -> System.currentTimeMillis() - 7L * 86_400_000
                "30 days" -> System.currentTimeMillis() - 30L * 86_400_000
                else -> 0L
            }
        val s by
            produceState<Stats.Summary?>(null, span, tracks) {
                value = withContext(Dispatchers.IO) { Stats.summary(since, tracks) }
            }
        val sum = s
        Column(Modifier.fillMaxSize()) {
            // The totals roll to their new figures when the time span changes.
            Front.SectionTop(
                MoreIcons.CHART,
                "Most played",
                Motion.rolling(
                    if (sum == null) "Counting…"
                    else
                        String.format("%,d", sum.plays) +
                            " plays · " +
                            BookUi.lengthWords(sum.minutes * 60_000).ifEmpty { "0 min" } +
                            " of music"
                ),
                back,
            )
            Column(
                Modifier.fillMaxSize().padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // The lit pill slides to the choice (motion 1).
                Motion.SlidingChips(listOf("7 days", "30 days", "All time"), span, look) { span = it }
                Motion.SlidingChips(listOf("Songs", "Artists", "Genres"), part, look) { part = it }
                if (sum == null) return@Column
                val lines =
                    when (part) {
                        "Songs" -> sum.songs
                        "Artists" -> sum.artists
                        else -> sum.genres
                    }
                if (lines.isEmpty()) {
                    Ui.Words(
                        if (span == "All time") "Nothing played yet."
                        else
                            "Nothing played in the last $span. Plays are counted with their date from 30 November 2026.",
                        15,
                        K.Soft,
                    )
                    return@Column
                }
                val top = lines.first().plays.coerceAtLeast(1)
                // The top three on a podium, rising in turn.
                if (lines.size >= 3) key(part) { Motion.Podium(lines.take(3).map { it.name to it.plays }) }
                // Each row keeps its place in the list by what it is, so a new time span moves rows to their new places
                // (motion 14) and their play counts roll (motion 7); a new list (Songs, Artists, Genres) comes in a row
                // at a time (motion 13) with its counts counting up (6) and bars growing (4).
                val keys =
                    remember(lines) {
                        val seen = HashSet<String>()
                        lines.mapIndexed { i, l ->
                            (l.track?.id ?: l.name).let { k -> if (seen.add(k)) k else "$k#$i" }
                        }
                    }
                val since = remember(part) { System.currentTimeMillis() }
                val still = Motion.still()
                // Swipe the list sideways for Songs, Artists and Genres.
                val parts = listOf("Songs", "Artists", "Genres")
                LazyColumn(
                    Modifier.weight(1f)
                        .then(
                            with(Motion) {
                                Modifier.swipeBetween(parts.size, parts.indexOf(part).coerceAtLeast(0)) {
                                    part = parts[it]
                                }
                            }
                        ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(lines.size, key = { part + "|" + keys[it] }) { i ->
                        val l = lines[i]
                        Row(
                            (if (still) Modifier else with(KueMotion) { glides() })
                                .then(with(Motion) { Modifier.arriving(i, since) })
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClickLabel = l.name) {
                                    when (part) {
                                        "Songs" -> {
                                            Playing.play(sum.songs.mapNotNull { it.track }, i)
                                            go(Screen.NowPlaying)
                                        }
                                        "Artists" -> go(Screen.ArtistPage(l.name))
                                        else -> go(Screen.GenrePage(l.name))
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Ui.Words(
                                (i + 1).toString(),
                                15,
                                if (i < 3) K.Accent else K.Soft,
                                bold = true,
                                modifier = Modifier.width(30.dp),
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Ui.Words(l.name, 15, bold = true)
                                if (l.track != null) Ui.Words(l.track.artist, 12, K.Soft)
                                Box(
                                    Modifier.fillMaxWidth()
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(K.Page.copy(alpha = 0.6f))
                                ) {
                                    Box(
                                        Modifier.fillMaxWidth(Motion.grown(l.plays.toFloat() / top))
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(K.KueBlue)
                                    )
                                }
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Ui.Words(String.format("%,d", Motion.counted(l.plays)), 15, bold = true)
                                Ui.Words(if (l.plays == 1) "play" else "plays", 12, K.Soft)
                            }
                        }
                    }
                    item { Spacer(Modifier.height(12.dp)) }
                }
            }
        }
    }
}
