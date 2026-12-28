// v2026.12.26
package art.kquinn.kuephone

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.DisposableEffect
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
 * A row of apps and folders in a box of its own. A Kue panel like any other: put on any page from Add, as many as
 * wanted, each with its own apps and folders (by its widget number) and 1 or 2 rows. Icons are the Kue card's size; a
 * row with more than fit swipes sideways. Tap opens; hold gives the app's or folder's menu. A new one starts with the
 * apps used most, and what is in it is changed with the page in view.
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

    /** Box [id] as a new one starts: one row, of the apps used most, to be changed from there. */
    fun start(id: Int) {
        val apps = (Phone.mostUsed(ROW) + Apps.all.map { it.key }.filter { it !in Phone.hidden }).distinct().take(ROW)
        Store.update { it.copy(boxes = it.boxes + (id to apps.map { k -> "a:$k" })) }
        rows(id, 1)
    }

    /** Box [id] with [n] rows, as tall as they need. */
    private fun rows(id: Int, n: Int) {
        Store.update { it.copy(boxRows = it.boxRows + (id to n)) }
        val tall = naturalFor(id) + 16
        Store.update { l ->
            l.widgets
                .firstOrNull { it.widgetId == id }
                ?.let { w ->
                    l.withHeight(id, tall + if (w.page >= 0) Phone.gapUnderDp else 0, Store.grid)
                } ?: l
        }
    }

    private const val ROW = 5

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
            val most = usual(maxWidth.value, iconAt(minOf(size, 100)))
            val (across, icon) = style.acrossIn(maxWidth.value, iconAt(size), most, iconAt(100))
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
                                    Thing.Most -> FolderIcon(mostUsed(), icon.dp)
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

    private enum class Tab(val word: String) {
        APPS("Apps"),
        FOLDERS("Folders"),
        ROWS("Rows"),
    }

    /**
     * What is in box [id], with the page seen small above, so each change shows on it at once: those in it in their
     * order, held and dragged to change that and tapped to take one off; and everything there is to choose from.
     */
    @Composable
    fun Edit(id: Int) {
        if (Store.layout.panelWidgets[id] != Panels.APPS) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        val picked = Store.layout.boxFor(id).filter { resolve(it) != null }
        val rows = Store.layout.boxRowsFor(id)
        var typed by remember { mutableStateOf("") }
        var tab by remember { mutableStateOf(Tab.APPS) }
        fun set(l: List<String>) = Store.update { it.copy(boxes = it.boxes + (id to l.distinct())) }
        fun flip(ref: String) = set(if (ref in picked) picked - ref else picked + ref)
        DisposableEffect(Unit) { onDispose { Arrange.under(0f) } }
        LaunchedEffect(id) { Store.layout.slotOf(id)?.page?.let { if (it >= 0) Nav.goToPage = it } }
        Sheets.Frame(
            Panels.name(Panels.APPS),
            { Sheets.Emblem(PhoneIcons.APPS) },
            onBounds = { Arrange.under(it.top) },
            tall = 0.56f,
        ) {
            if (picked.isEmpty()) Words("Tap what you want in it.", 13, K.Soft)
            else {
                IconGrid.Order(
                    picked,
                    { name(it) },
                    { Picture(it) },
                    onOrder = { set(it) },
                    onOff = { set(picked - it) },
                )
                Words("Hold and drag to change their order. Tap one to take it off.", 13, K.Soft)
            }
            Styles.Chips(Tab.entries.map { it.word }, tab.ordinal) { tab = Tab.entries[it] }
            when (tab) {
                Tab.APPS -> {
                    Find(typed) { typed = it }
                    val look = typed.trim()
                    val apps = Apps.all.filter { it.key !in Phone.hidden && Alphabet.has(it.label, look) }
                    IconGrid.Choose(
                        apps.take(LIST).map { "a:" + it.key to it.label },
                        { it in picked },
                        { Picture(it) },
                    ) {
                        flip(it)
                    }
                    if (apps.size > LIST)
                        Words((apps.size - LIST).toString() + " more. Type a name to find them.", 13, K.Soft)
                }
                Tab.FOLDERS -> {
                    val all = listOf(MOST) + ownFolders().map { "f:" + it.id }
                    IconGrid.Choose(all.map { it to name(it) }, { it in picked }, { Picture(it) }) { flip(it) }
                    if (all.any { it !in picked })
                        Button("Add them all", icon = KueSettings.Icons.PLUS) { set(picked + all) }
                }
                Tab.ROWS -> {
                    KueSettings.Choices("Rows", listOf("1", "2"), rows - 1, K.look) { n ->
                        rows(id, n + 1)
                    }
                    StyleCard.Icons(id, Store.layout.styleFor(id))
                }
            }
        }
    }

    private const val LIST = 150

    /** [ref] as it is in the box. */
    @Composable
    private fun Picture(ref: String) {
        when (val t = resolve(ref)) {
            Thing.Most -> FolderIcon(mostUsed(), 44.dp)
            is Thing.Folder -> FolderIcon(t.f, 44.dp)
            is Thing.App -> AppIcon(t.key, 44.dp)
            null -> {}
        }
    }

    /** The Most used folder, looking like the other folders. */
    @Composable
    private fun mostUsed(): FolderItem {
        val apps = remember(Nav.resumes, Apps.all) { Phone.mostUsed(RowsView.MOST_USED) }
        val like = Store.layout.home.filterIsInstance<FolderItem>().firstOrNull()
        return FolderItem(
            "most-used",
            "Most used",
            apps,
            colour = like?.colour ?: 0L,
            look = (like?.look ?: 2).let { if (it == 3) 2 else it },
            edge = like?.edge ?: 0L,
            shape = like?.shape ?: 0,
        )
    }
}
