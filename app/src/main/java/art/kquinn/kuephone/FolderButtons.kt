// v2026.12.25
package art.kquinn.kuephone

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import art.kquinn.kuephone.KueSettings.surface

/** Whether [key] is a button (or a person, a health reading or the battery) and not an app. */
fun isButton(key: String): Boolean = key in Panels.BUTTONS

/** How many are in a folder, in words. */
fun FolderItem.holding(): String {
    val buttons = apps.count { isButton(it) }
    fun say(n: Int, one: String) = "$n $one" + if (n == 1) "" else "s"
    return listOfNotNull(
            say(apps.size - buttons, "app").takeIf { apps.size > buttons },
            say(buttons, "button").takeIf { buttons > 0 },
        )
        .joinToString(", ")
}

/** Button [id] off its page, or out of the dock, and last in folder [folderId], looking there as it was dressed. */
fun Layout.intoFolder(id: Int, folderId: String): Layout {
    val key = panelWidgets[id]?.takeIf { isButton(it) } ?: return this
    if (folder(folderId) == null) return this
    val worn = panelStyles[id]
    val l = takeOff(id).addToFolder(key, folderId)
    if (worn == null || key in covers || !Functions.drawn(key)) return l
    val plain = PanelStyle()
    if (listOf(worn.fill, worn.edge, worn.ink) == listOf(plain.fill, plain.edge, plain.ink) && worn.sign.isEmpty())
        return l
    val cover =
        AppCover(
            sign = worn.sign.ifEmpty { Functions.iconOf(key) },
            fill = if (worn.fill == Paint.OWN) Paint.BOX else worn.fill,
            edge = if (worn.edge == Paint.OWN) Paint.NONE else worn.edge,
            wide = worn.wide.coerceIn(1, 4),
            ink = worn.ink,
        )
    return l.copy(covers = l.covers + (key to cover))
}

/** [key] out of the folder it is in and nowhere else; a folder with nothing left in it goes. */
fun Layout.outOfFolders(key: String): Layout = unfiled(key).tidyFolders()

/**
 * Buttons kept in folders, among the apps there. In one a button is an icon like theirs: a tap does what it does
 * anywhere, and out of the folder it is a button on a page or in the dock again.
 */
object FolderButtons {
    /** Button [key] as an icon [size] across. */
    @Composable
    fun Icon(key: String, size: Dp, modifier: Modifier = Modifier) {
        if (People.idOf(key) != null) {
            Box(modifier.size(size)) { People.Face(People.who(key), PanelStyle(shape = 1, word = false)) }
            return
        }
        val shape = IconLook.composeShape(Phone.iconShape)
        Box(
            // As its box is on a page; very small, only the tile.
            modifier
                .size(size)
                .then(
                    if (size < 26.dp) Modifier.clip(shape).background(K.Raised)
                    else Modifier.surface(K.look, shape, K.Raised)
                ),
            contentAlignment = Alignment.Center,
        ) {
            // In its own colours whatever the folder is in, and bigger on its tile where that is very small.
            CompositionLocalProvider(LocalInks provides null) {
                val sign = size * if (size < 26.dp) 0.76f else 0.58f
                if (Functions.drawn(key))
                    KueSettings.Icon(Functions.iconOf(key), sign, Pen.sign, 2f, filled = Functions.lit(key))
                else KueCard.Sign(key, PanelStyle(face = 3), sign)
            }
        }
    }

    /** Does what button [key] is for. */
    fun press(context: Context, key: String) {
        val reading = Panels.reading(key)
        when {
            People.idOf(key) != null -> People.ring(context, key)
            reading != null -> KueCard.openReading(context, reading)
            key == Voice.KEY && Voice.waitingFor -> Voice.stop()
            else -> KueCard.press(context, key)
        }
    }

    /** Button [id], on a page or in the dock, into folder [folderId]. It can be undone for a while. */
    fun put(id: Int, folderId: String) {
        val was = Store.layout
        val name = was.panelWidgets[id]?.let { Panels.name(it) } ?: return
        val folder = was.folder(folderId)?.name ?: return
        Nav.resizing = null
        Store.update { it.intoFolder(id, folderId) }
        Report.note("a button into a folder")
        KueCard.offerUndo(
            "$name is in $folder",
            was,
            clearOfDock = was.dock.any { it.id == folderId } || was.slotOf(id)?.page == Layout.DOCK_PAGE,
        )
    }

    /** Button [key] out of its folder and a button again: in the dock, or on the page showing. */
    fun takeOut(key: String, dock: Boolean) {
        Store.update { it.outOfFolders(key) }
        Nav.sheet = null
        Report.note("a button out of a folder")
        if (dock)
            Store.update {
                it.addPanelWidget(key, Layout.DOCK_PAGE).let { l -> l.intoDock(l.panelWidgets.keys.min()) }
            }
        else PanelsSheet.put(key, if (Nav.onFeed) Layout.FEED_PAGE else Nav.page)
    }

    /** Whether folder [id] is in the dock, where what comes out of it goes then. */
    fun docked(id: String): Boolean = Store.layout.dock.any { it.id == id }

    /** Which folder button [id] is to go in. */
    @Composable
    fun Choose(id: Int) {
        val layout = Store.layout
        val key = layout.panelWidgets[id]
        if (key == null) {
            LaunchedEffect(Unit) { Nav.sheet = null }
            return
        }
        val name = Panels.name(key)
        Sheets.Frame("Put $name in a folder", { Sheets.Emblem(PhoneIcons.FOLDER) }) {
            val folders = FolderSort.now((layout.home + layout.dock).filterIsInstance<FolderItem>())
            if (folders.size > 1) FolderSort.Chips()
            for (f in folders) Sheets.LinkRow(f.name, picture = { FolderIcon(f, 32.dp) }) {
                Nav.sheet = null
                put(id, f.id)
            }
            Sheets.LinkRow("New folder", picture = { KueSettings.Icon(KueSettings.Icons.PLUS, 26.dp, K.Accent) }) {
                val made = Store.newId()
                Store.update { it.takeOff(id).newFolder(key, made, "Folder") }
                Nav.sheet = Sheet.Rename(folderId = made)
            }
        }
    }
}
