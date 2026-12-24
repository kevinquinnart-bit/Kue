// v2026.12.24
package art.kquinn.kuephone

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * The dock's own menu. Held on an empty place in the dock or the dock's background: add an app or folder, add a row,
 * and how the dock looks, all in one sheet. Adding goes straight into the first empty place; it is saved as it is
 * tapped.
 */
object DockSheets {
    /** How many places the dock has free. */
    private fun free(): Int = Phone.dockMax - Store.layout.dock.count { it !is Gap }

    /** Puts [item] in the dock's first empty place (taken from the home screen if it is there). */
    private fun put(item: Item): Boolean {
        val l = Store.layout
        if (free() <= 0) {
            Ui.say("The dock is full. Hold one in it and Remove it, or add a second row.")
            return false
        }
        val at = l.dock.indexOfFirst { it is Gap }.let { if (it < 0) l.dock.size else it }
        Store.update { it.placeInDock(item.id, at, item, Phone.dockMax) }
        return true
    }

    @Composable
    fun Menu() {
        val look = K.look
        val n = free()
        Sheets.Frame(
            "Dock",
            { Sheets.Emblem(DOCK) },
            if (n > 0) "$n free " + (if (n == 1) "place" else "places") else "Full",
        ) {
            KueSettings.Quick(
                listOf(
                    KueSettings.Act(KueSettings.Icons.PLUS, "Add apps") { Nav.sheet = Sheet.DockAdd },
                    KueSettings.Act(PhoneIcons.CALL, "Buttons") { Nav.sheet = Sheet.Buttons(true) },
                    KueSettings.Act(PhoneIcons.CONTACT, "People") { Nav.sheet = Sheet.People(true) },
                    // The way there from a page too full to hold an empty place of.
                    KueSettings.Act(KueSettings.Icons.HUB, "Home screen") { Nav.sheet = Sheet.HomeMenu },
                ),
                look,
            )
            KueSettings.Choices(
                "Look",
                listOf("Kue dark", "Clear", "Wallpaper colour", "Lighter band"),
                Phone.dockStyle,
                look,
                PhoneIcons.PALETTE,
            ) {
                Phone.chooseDockStyle(it)
            }
            KueSettings.Stepper("Apps across", Phone.dockColumns, 4, 5, look, icon = PhoneIcons.APPS) {
                Phone.chooseDockColumns(it)
            }
            KueSettings.Stepper("Rows", Phone.dockRows, 1, 2, look, icon = KueSettings.Icons.VIEW_LIST) {
                Phone.chooseDockRows(it)
            }
            if (Phone.dockRows == 2)
                KueSettings.Toggle(
                    "Swipe up for row 2",
                    "",
                    Phone.dockExpand,
                    look,
                    PhoneIcons.UP,
                ) {
                    Phone.chooseDockExpand(it)
                }
            KueSettings.Toggle("Names", "", Phone.dockNames, look, NAMES) { Phone.chooseDockNames(it) }
            KueSettings.Toggle("Same size as on the page", "", Phone.dockIconSame, look, PhoneIcons.RESIZE) {
                Phone.chooseDockIconSame(it)
            }
        }
    }

    /** A screen with its dock along the foot. */
    private const val DOCK = "M4 4h16v16H4zM4 15h16M8 17.5v.01M12 17.5v.01M16 17.5v.01"

    /** A capital A: words. */
    private const val NAMES = "M5 19L12 5l7 14M7.5 14h9"

    /** Folders and apps to tap into the dock; each goes in at once. */
    @Composable
    fun Add() {
        var typed by remember { mutableStateOf("") }
        Sheets.Frame("Add to the dock", { Sheets.Emblem(DOCK) }) {
            val n = free()
            Words(
                if (n > 0) "Tap one to put it in the dock. $n free."
                else "The dock is full. Hold one in it and Remove it, or add a second row.",
                13,
                K.Soft,
            )
            val inDock = Store.layout.dock.map { it.id }.toSet()
            val folders =
                Store.layout.home
                    .filterIsInstance<FolderItem>()
                    .filter { it.apps.isNotEmpty() }
                    .sortedByDescending { f -> f.apps.sumOf { Phone.usesOf(it) } }
            if (folders.isNotEmpty()) {
                KueSettings.GroupLabel("Your folders", K.look)
                for (f in folders) key(f.id) {
                    Sheets.LinkRow(f.name, picture = { FolderIcon(f, 32.dp) }) {
                        if (put(f)) Ui.say(f.name + " is in the dock")
                    }
                }
            }
            KueSettings.GroupLabel("Apps", K.look, Modifier.padding(top = 8.dp))
            Find(typed) { typed = it }
            val apps =
                Apps.all.filter {
                    AppItem(it.key).id !in inDock &&
                        it.key !in Phone.hidden &&
                        it.label.contains(typed.trim(), ignoreCase = true)
                }
            for (e in apps.take(150)) key(e.key) {
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) {
                            if (put(AppItem(e.key))) Ui.say(e.label + " is in the dock")
                        }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(e.key, 32.dp)
                    Spacer(Modifier.width(12.dp))
                    Words(e.label, 15, modifier = Modifier.weight(1f))
                    KueSettings.Icon(KueSettings.Icons.PLUS, 22.dp, K.Accent)
                }
            }
            if (apps.size > 150) Words((apps.size - 150).toString() + " more. Type a name to find them.", 13, K.Soft)
        }
    }
}
