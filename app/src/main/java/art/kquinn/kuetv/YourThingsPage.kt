// v2026.12.24
package art.kquinn.kuetv

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// Your things

/**
 * Settings › Your things: History (everything played, newest first; OK plays it again) and Profiles (switch, add, a
 * PIN, a kids profile). [first] lands the remote on the page's first row.
 */
@Composable
internal fun YourThingsPage(fold: @Composable (String, @Composable () -> Unit) -> Unit, play: (History.Entry) -> Unit) {
    val first: () -> Modifier = { Modifier }
    val context = LocalContext.current
    val profiles = remember(Profiles.changes) { Profiles.all(context) }
    val current = remember(Profiles.changes) { Profiles.current(context) }
    // Switching to a profile with a PIN: the PIN is asked for first.
    var pinFor by remember { mutableStateOf<Profiles.Profile?>(null) }
    var typedPin by remember { mutableStateOf("") }
    var said by remember { mutableStateOf<Status?>(null) }
    // Adding a profile: its name, and whether it is a kids profile.
    var adding by remember { mutableStateOf<Boolean?>(null) }
    var newName by remember { mutableStateOf("") }
    var settingPin by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    // A new PIN is typed twice.
    var newPin2 by remember { mutableStateOf("") }

    fold("Profiles") {
        said?.let { StatusBox(it) }
        val asking = pinFor
        when {
            asking != null -> {
                Field("PIN for " + asking.name, typedPin, secret = true, modifier = first()) {
                    typedPin = it.filter(Char::isDigit).take(8)
                }
                FocusRow(
                    "Switch to " + asking.name,
                    {
                        if (typedPin == asking.pin) {
                            Profiles.switchTo(context, asking.id)
                            pinFor = null
                        } else {
                            said = Status("That isn't the PIN for " + asking.name + ".", Status.FAIL)
                        }
                        typedPin = ""
                    },
                    look = Look.MAIN,
                )
                FocusRow(
                    "Cancel",
                    {
                        pinFor = null
                        typedPin = ""
                    },
                    look = Look.OTHER,
                )
            }
            adding != null -> {
                Field("Name", newName, modifier = first()) { newName = it.take(24) }
                FocusRow(
                    "Kids profile: " + if (adding == true) "on, hides adult categories" else "off",
                    { adding = adding != true },
                    look = Look.OTHER,
                )
                FocusRow(
                    "Add this profile",
                    {
                        val made = Profiles.add(context, newName, adding == true)
                        said = Status("Added " + made.name + ". Choose it below to switch to it.", Status.OK)
                        adding = null
                        newName = ""
                    },
                    look = Look.MAIN,
                )
                FocusRow(
                    "Cancel",
                    {
                        adding = null
                        newName = ""
                    },
                    look = Look.OTHER,
                )
            }
            settingPin -> {
                Field(
                    "New PIN for " + current.name + " (numbers only; leave empty for none)",
                    newPin,
                    secret = true,
                    modifier = first(),
                ) {
                    newPin = it.filter(Char::isDigit).take(8)
                }
                if (newPin.isNotEmpty())
                    Field("The new PIN again", newPin2, secret = true) { newPin2 = it.filter(Char::isDigit).take(8) }
                FocusRow(
                    "Save the PIN",
                    {
                        if (newPin.isNotEmpty() && newPin != newPin2) {
                            said = Status("The two PINs aren't the same. Type the new PIN again.", Status.WARN)
                            newPin2 = ""
                        } else {
                            Profiles.setPin(context, current.id, newPin)
                            said =
                                Status(
                                    if (newPin.isEmpty()) current.name + " has no PIN now."
                                    else current.name + " now asks for its PIN.",
                                    Status.OK,
                                )
                            settingPin = false
                            newPin = ""
                            newPin2 = ""
                        }
                    },
                    look = Look.MAIN,
                )
                FocusRow(
                    "Cancel",
                    {
                        settingPin = false
                        newPin = ""
                        newPin2 = ""
                    },
                    look = Look.OTHER,
                )
            }
            else -> {
                var given = false
                for (p in profiles) {
                    val using = p.id == current.id
                    FocusRow(
                        (if (using) "● " else "") +
                            p.name +
                            (if (p.kids) " · kids" else "") +
                            (if (p.pin.isNotEmpty()) " · PIN" else ""),
                        {
                            when {
                                using -> Unit
                                p.pin.isEmpty() -> Profiles.switchTo(context, p.id)
                                else -> {
                                    pinFor = p
                                    said = null
                                }
                            }
                        },
                        if (!given) {
                            given = true
                            first()
                        } else Modifier,
                        look = Look.OTHER,
                        drawn = KueSettings.Icons.pictures[p.picture]?.second,
                        below =
                            when {
                                using -> "In use"
                                p.id.isEmpty() -> "OK to switch to it"
                                else -> "OK to switch to it · hold OK to remove it and everything kept for it"
                            },
                        onHold =
                            if (using || p.id.isEmpty()) null
                            else
                                ({
                                    Profiles.remove(context, p.id)
                                    said = Status("Removed " + p.name + ".", Status.OK)
                                }),
                    )
                }
                FocusRow(
                    "Picture for " +
                        current.name +
                        ": " +
                        (KueSettings.Icons.pictures[current.picture]?.first ?: "none"),
                    { Profiles.nextPicture(context, current.id) },
                    look = Look.OTHER,
                    below = "OK for the next one",
                    drawn = KueSettings.Icons.pictures[current.picture]?.second,
                )
                FocusRow(
                    "Add a profile",
                    {
                        adding = false
                        said = null
                    },
                    look = Look.OTHER,
                )
                FocusRow(
                    "Add a kids profile",
                    {
                        adding = true
                        newName = "Kids"
                        said = null
                    },
                    look = Look.OTHER,
                )
                FocusRow(
                    if (current.pin.isEmpty()) "Set a PIN for " + current.name
                    else "Change or remove " + current.name + "'s PIN",
                    {
                        settingPin = true
                        said = null
                    },
                    look = Look.OTHER,
                )
            }
        }
    }

    val history = remember(History.changes, Profiles.changes) { History.all(context) }
    fold("History") {
        if (history.isEmpty()) Note("Nothing played yet in this profile.")
        val clock = remember { SimpleDateFormat("EEE d MMM, HH:mm", Locale.UK) }
        for (e in history.take(40)) {
            FocusRow(
                e.name,
                { play(e) },
                look = Look.OTHER,
                below =
                    when (e.kind) {
                        History.LIVE -> "Live TV"
                        History.FILM -> "Movie or episode"
                        else -> "Catch-up or recording"
                    } + " · " + clock.format(Date(e.atMs)),
            )
        }
        if (history.isNotEmpty())
            FocusRow("Clear history", { History.clear(context) }, look = Look.OTHER, below = "Only this profile's")
    }
}
