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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Most played (Kevin, 30 November 2026): your top songs, artists and genres, this week, this month or all time. */
object StatsUi {
    private val look get() = Ui.look

    @Composable
    fun Page(back: () -> Unit, go: (Screen) -> Unit) {
        var span by rememberSaveable { mutableStateOf("All time") }
        var part by rememberSaveable { mutableStateOf("Songs") }
        val tracks = Scanner.view.songs
        val since = when (span) {
            "7 days" -> System.currentTimeMillis() - 7L * 86_400_000
            "30 days" -> System.currentTimeMillis() - 30L * 86_400_000
            else -> 0L
        }
        val s by produceState<Stats.Summary?>(null, span, tracks) { value = withContext(Dispatchers.IO) { Stats.summary(since, tracks) } }
        Column(Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val sum = s
            Front.SectionTop(MoreIcons.CHART, "Most played", if (sum == null) "Counting…" else
                String.format("%,d", sum.plays) + " plays · " + BookUi.lengthWords(sum.minutes * 60_000).ifEmpty { "0 min" } + " of music", back)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in listOf("7 days", "30 days", "All time")) KueSettings.SubChip(p, span == p, look, Modifier.weight(1f)) { span = p }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in listOf("Songs", "Artists", "Genres")) KueSettings.SubChip(p, part == p, look, Modifier.weight(1f)) { part = p }
            }
            if (sum == null) return@Column
            val lines = when (part) { "Songs" -> sum.songs; "Artists" -> sum.artists; else -> sum.genres }
            if (lines.isEmpty()) {
                Ui.Words(if (span == "All time") "Nothing played yet." else "Nothing played in the last $span. Plays are counted with their date from 30 November 2026.", 15, K.Soft, lines = 3)
                return@Column
            }
            val top = lines.first().plays.coerceAtLeast(1)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(lines.size) { i ->
                    val l = lines[i]
                    Row(
                        Modifier.fillMaxWidth().then(with(KueSettings) { Modifier.kueBox(look, 14.dp) }).clickable(onClickLabel = l.name) {
                            when (part) {
                                "Songs" -> { Playing.play(sum.songs.mapNotNull { it.track }, i); go(Screen.NowPlaying) }
                                "Artists" -> go(Screen.ArtistPage(l.name))
                                else -> go(Screen.GenrePage(l.name))
                            }
                        }.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Ui.Words((i + 1).toString(), 16, if (i < 3) K.Accent else K.Soft, bold = true, modifier = Modifier.width(30.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Ui.Words(l.name, 15, bold = true)
                            if (l.track != null) Ui.Words(l.track.artist, 12, K.Soft)
                            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(K.Page.copy(alpha = 0.6f))) {
                                Box(Modifier.fillMaxWidth(l.plays.toFloat() / top).height(4.dp).clip(CircleShape).background(K.KueBlue))
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Ui.Words(String.format("%,d", l.plays), 15, bold = true)
                            Ui.Words(if (l.plays == 1) "play" else "plays", 11, K.Soft)
                        }
                    }
                }
                item { Spacer(Modifier.height(12.dp)) }
            }
        }
    }
}
