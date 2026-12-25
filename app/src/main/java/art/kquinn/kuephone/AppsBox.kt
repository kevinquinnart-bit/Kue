// v2026.12.25
package art.kquinn.kuephone

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Apps and folders in a box of its own. A Kue panel like any other: put on any page from Add, as many as wanted, each
 * with its own apps and folders (by its widget number) and 1 or 2 rows. Icons are the Kue card's size; a row with more
 * than fit swipes sideways. Tap opens; hold gives the app's or folder's menu. Chosen from a tick list that saves as it
 * is ticked. A new box starts with the person's own folders ticked, the ones they use most first, with Most used
 * leading; Select all ticks every folder.
 */
object AppsBox {
    /**
     * What [ref] ("f:" folder id or "a:" app key) is still there for: a folder on the home screen or an app on the
     * phone.
     */
    private sealed class Thing {
        data class Folder(val f: FolderItem) : Thing()

        data class App(val key: String) : Thing()

        /** The Most used folder: the apps opened most, filled by KuePhone. */
        data object Most : Thing()
    }

    private const val MOST = "m:most"

    private fun resolve(ref: String): Thing? =
        when {
            ref == MOST -> Thing.Most
            ref.startsWith("f:") -> Store.layout.folder(ref.drop(2))?.let { Thing.Folder(it) }
            ref.startsWith("a:") ->
                ref.drop(2).takeIf { Apps.byKey[it] != null || Pins.isPin(it) }?.let { Thing.App(it) }
            else -> null
        }

    private fun name(ref: String): String =
        when (val t = resolve(ref)) {
            Thing.Most -> "Most used"
            is Thing.Folder -> t.f.name
            is Thing.App -> Apps.labelOf(t.key)
            null -> "Gone"
        }

    /** This person's folders, the ones whose apps they open most first. */
    private fun ownFolders(): List<FolderItem> =
        (Store.layout.home + Store.layout.dock)
            .filterIsInstance<FolderItem>()
            .filter { it.apps.isNotEmpty() }
            .sortedByDescending { f -> f.apps.sumOf { Phone.usesOf(it) } }

    /** What a new box suggests: Most used, then the person's own folders by use, as many as two rows hold. */
    private fun suggested(rows: Int): List<String> = (listOf(MOST) + ownFolders().map { "f:" + it.id }).take(5 * rows)

    private fun nameOf(t: Thing): String =
        when (t) {
            Thing.Most -> "Most used"
            is Thing.Folder -> t.f.name
            is Thing.App -> Apps.labelOf(t.key)
        }

    /** How tall box [id] is with its rows, each its icons, their names on two lines and a little room. */
    fun naturalFor(id: Int): Int {
        val s = Store.layout.styleFor(id)
        val name = if (Phone.labels && s.word) nameDp(2, s.nameBy(), KueSettings.textScale) else 0f
        return (Store.layout.boxRowsFor(id) * (iconAt(s.size) + 10f + name) + 12f).toInt()
    }

    /** How many to a row box [id] has as it comes, [wide] dp wide inside: as many as fit at their own size. */
    fun usual(wide: Float, icon: Int): Int = (wide / (icon + 14f)).toInt().coerceAtLeast(3)

    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun Panel(id: Int) {
        val context = LocalContext.current
        val layout = Store.layout
        val things = layout.boxFor(id).mapNotNull { resolve(it) }
        if (things.isEmpty()) {
            Box(
                Modifier.fillMaxSize().heightIn(min = 60.dp).clip(RoundedCornerShape(12.dp)).clickable {
                    Nav.sheet = Sheet.BoxEdit(id)
                },
                contentAlignment = Alignment.Center,
            ) {
                Words("Tap to choose apps and folders", 15, Pen.cue, centre = true)
            }
            return
        }
        val rows = layout.boxRowsFor(id).coerceAtMost(things.size)
        val per = (things.size + rows - 1) / rows
        val style = layout.styleFor(id)
        val letters = LocalDensity.current.fontScale
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // As big as they are asked to be, and smaller where that is more than the box is tall.
            val named = Phone.labels && style.word
            val room = maxHeight.value / rows
            fun fits(n: Int) = iconAt(n) + 6f + (if (named) nameDp(1, style.nameBy(n), letters) else 0f) <= room
            val size = (style.size downTo LEAST_SIZE).firstOrNull { fits(it) } ?: LEAST_SIZE
            val by = style.nameBy(size)
            // As many across as fit, or as were asked for; the rest of a row swipes along.
            val most = usual(maxWidth.value, iconAt(size))
            val (across, icon) = style.acrossIn(maxWidth.value, iconAt(size), most)
            val cellW = maxWidth / across
            // Two lines for the names when one is too long for one, where the box is tall enough.
            val two =
                named &&
                    Home.twoLines("b$id", things.map { nameOf(it) }, cellW, by) &&
                    room >= icon + 6f + nameDp(2, by, letters)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.SpaceEvenly) {
                for (row in things.chunked(per)) {
                    LazyRow(Modifier.fillMaxWidth()) {
                        items(row) { t ->
                            val label = nameOf(t)
                            Column(
                                Modifier.width(cellW)
                                    .clip(RoundedCornerShape(12.dp))
                                    .ownHold()
                                    .combinedClickable(
                                        onClickLabel = "Open $label",
                                        onLongClick = {
                                            Nav.sheet =
                                                when (t) {
                                                    Thing.Most -> Sheet.BoxEdit(id)
                                                    is Thing.Folder -> Sheet.FolderMenu(t.f.id)
                                                    is Thing.App -> Sheet.AppMenu(t.key)
                                                }
                                        },
                                        onClick = {
                                            when (t) {
                                                Thing.Most -> Nav.sheet = Sheet.MostUsed
                                                is Thing.App -> Apps.open(context, t.key)
                                                is Thing.Folder ->
                                                    if (t.f.cover && t.f.apps.isNotEmpty())
                                                        Apps.open(context, t.f.apps[0])
                                                    else Nav.sheet = Sheet.FolderView(t.f.id)
                                            }
                                        },
                                    )
                                    .padding(vertical = 2.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                when (t) {
                                    Thing.Most -> {
                                        val apps =
                                            remember(Nav.resumes, Apps.all) { Phone.mostUsed(RowsView.MOST_USED) }
                                        val like = Store.layout.home.filterIsInstance<FolderItem>().firstOrNull()
                                        FolderIcon(
                                            FolderItem(
                                                "most-used",
                                                "Most used",
                                                apps,
                                                colour = like?.colour ?: 0L,
                                                look = (like?.look ?: 2).let { if (it == 3) 2 else it },
                                                edge = like?.edge ?: 0L,
                                                shape = like?.shape ?: 0,
                                            ),
                                            icon.dp,
                                        )
                                    }
                                    is Thing.Folder -> FolderIcon(t.f, icon.dp)
                                    is Thing.App -> AppIcon(t.key, icon.dp)
                                }
                                if (named) {
                                    Spacer(Modifier.height(2.dp))
                                    Home.Label(label, if (two) 2 else 1, by, room = cellW)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    /** Choosing box [id]'s apps and folders and its rows; each tick is kept straight away. */
    @Composable
    fun Edit(id: Int) {
        val picked = Store.layout.boxFor(id)
        val rows = Store.layout.boxRowsFor(id)
        var typed by remember { mutableStateOf("") }
        val set = { l: List<String> -> Store.update { it.copy(boxes = it.boxes + (id to l.distinct())) } }
        // A new box starts with the person's own folders ticked, the ones they use most first.
        val fresh = remember(id) { picked.isEmpty() }
        LaunchedEffect(id) { if (fresh) set(suggested(rows)) }
        Sheets.Frame("Apps and folders", { Sheets.Emblem(PhoneIcons.APPS) }) {
            Words(
                when {
                    picked.isEmpty() -> "Tick the folders and apps for this box."
                    fresh ->
                        "Your own folders are ticked, the ones you use most first. Untick any or tick more; it saves as you go."
                    else -> picked.size.toString() + " in this box. The arrows change the order."
                },
                13,
                K.Soft,
            )
            KueSettings.Choices("Rows", listOf("1 row", "2 rows"), rows - 1, K.look) { n ->
                Store.update { it.copy(boxRows = it.boxRows + (id to n + 1)) }
                Widgets.fitPending += id
            }
            if (picked.isNotEmpty()) {
                KueSettings.GroupLabel("In this box", K.look, Modifier.padding(top = 8.dp))
                for ((i, ref) in picked.withIndex()) androidx.compose.runtime.key(ref) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Tick(name(ref), true, Modifier.weight(1f)) { set(picked - ref) }
                        if (i > 0)
                            IconButton(PhoneIcons.UP, "Move up") {
                                set(picked.toMutableList().also { it.add(i - 1, it.removeAt(i)) })
                            }
                        if (i < picked.size - 1)
                            IconButton(PhoneIcons.DOWN, "Move down") {
                                set(picked.toMutableList().also { it.add(i + 1, it.removeAt(i)) })
                            }
                    }
                }
            }
            // Every folder of this person's, the most used first, with Select all.
            val all = listOf(MOST) + ownFolders().map { "f:" + it.id }
            val folders = all.filter { it !in picked }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KueSettings.GroupLabel("Your folders", K.look, Modifier.weight(1f))
                if (folders.isNotEmpty())
                    Button("Select all", icon = KueSettings.Icons.BOX_TICK) { set(picked + folders) }
                else Button("Untick all", icon = KueSettings.Icons.BOX) { set(picked.filter { it !in all }) }
            }
            for (ref in folders) androidx.compose.runtime.key(ref) {
                val n =
                    resolve(ref).let { t ->
                        if (t is Thing.Folder) "  ·  " + t.f.apps.size + (if (t.f.apps.size == 1) " app" else " apps")
                        else ""
                    }
                Tick(name(ref) + n, false, Modifier.fillMaxWidth()) { set(picked + ref) }
            }
            KueSettings.GroupLabel("Apps", K.look, Modifier.padding(top = 8.dp))
            Find(typed) { typed = it }
            val apps =
                Apps.all.filter {
                    "a:" + it.key !in picked &&
                        it.key !in Phone.hidden &&
                        it.label.contains(typed.trim(), ignoreCase = true)
                }
            for (e in apps.take(150)) androidx.compose.runtime.key(e.key) {
                Tick(e.label, false, picture = { AppIcon(e.key, 32.dp) }) { set(picked + ("a:" + e.key)) }
            }
            if (apps.size > 150) Words((apps.size - 150).toString() + " more. Type a name to find them.", 13, K.Soft)
        }
    }
}
