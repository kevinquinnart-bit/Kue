// v2026.12.24
package art.kquinn.kuesounds

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import art.kquinn.kuesounds.KueSettings.surface

/**
 * More, the fifth place on Music's bar: the parts that don't fit on the bar, in one list, instead of a row of buttons
 * along the top of every part. Parts turned off in Settings › Parts shown under More are left out.
 */
@Composable
internal fun Ui.MorePage(go: (Screen) -> Unit, open: (Tab) -> Unit) {
    val hidden = PlayPrefs.changes.let { PlayPrefs.hiddenParts }
    val favs = remember(Sync.entries) { Sync.favouriteIds().size }
    val rows =
        listOf(
                Triple(
                    Tab.FAVOURITES,
                    KueSettings.Icons.STAR,
                    if (favs == 1) "1 song" else String.format("%,d songs", favs),
                ),
                Triple(Tab.GENRES, KueSettings.Icons.GENRE, "Your music by its kind"),
                Triple(Tab.COMPOSERS, KueSettings.Icons.COMPOSER, "Who wrote it"),
                Triple(Tab.ON_PHONE, KueSettings.Icons.PHONE, "Saved to play with no internet"),
                Triple(Tab.FOLDERS, MoreIcons.FOLDER, "As they are in your Drive"),
            )
            .filter { it.first.name !in hidden }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(rows, key = { it.first.name }) { (t, icon, line) -> MoreRow(t.label, icon, line) { open(t) } }
        // Your own labels, on songs, books and episodes.
        item(key = "tags") {
            val tags = remember(Sync.entries) { Tags.all().size }
            MoreRow(
                "Tags",
                ExtrasUi.TAG,
                if (tags == 0) "Your own labels, like Running or Christmas"
                else if (tags == 1) "1 tag" else "$tags tags",
            ) {
                go(Screen.Tags)
            }
        }
    }
}

@Composable
private fun Ui.MoreRow(name: String, icon: String, line: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 64.dp)
            .surface(Ui.look, RoundedCornerShape(12.dp))
            .clickable(onClickLabel = name, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KueSettings.Icon(icon, 26.dp, K.Accent, SongIcons.lineFor(icon, 2f))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Words(name, 17, bold = true)
            Words(line, 13, K.Soft)
        }
        KueSettings.Icon(KueSettings.Icons.CHEVRON, 18.dp, K.Soft, 2f)
    }
}
