// v2026.12.31
package art.kquinn.kuetv

import androidx.compose.runtime.staticCompositionLocalOf

/** True inside Settings, where every row gets a drawn icon of its own ([SettingIcons.forLabel]). */
val LocalSettingIcons = staticCompositionLocalOf { false }

/**
 * A drawn icon for each row in Settings by what the row is. Rows are known by the words in their name, so a row whose
 * words change ("Subtitles: on") keeps its icon. Rows that list things of the viewer's own (an add-on, a provider) get
 * a small dot.
 */
object SettingIcons {
    private val byWords: List<Pair<List<String>, String>> =
        listOf(
            listOf("‹", "back to settings") to KueSettings.Icons.BACK,
            listOf("yes, restore") to KueSettings.Icons.TICK,
            listOf("cancel", "close the search", "no, keep", "stop adding") to KueSettings.Icons.CROSS,
            listOf("search") to KueSettings.Icons.SEARCH,
            listOf("watching") to KueSettings.Icons.PLAY,
            listOf("^this tv") to TvSettingIcons.TV,
            listOf("your town", "where this tv is") to TvSettingIcons.PLACE,
            listOf("sound to suit") to KueSettings.Icons.EQUALISER,
            listOf("vpn") to KueSettings.Icons.PRIVACY,
            listOf("notification") to KueSettings.Icons.NOTICES,
            listOf("look and feel") to KueSettings.Icons.LOOK,
            listOf("opening animation") to KueSettings.Icons.PLAY,
            listOf("also in your lists") to KueSettings.Icons.STAR,
            listOf("help") to KueSettings.Icons.HELP,
            listOf("profile") to KueSettings.Icons.PERSON,
            listOf("account") to KueSettings.Icons.ACCOUNT,
            listOf("kuesounds", "kuevault", "kue apps") to KueSettings.Icons.KUE,
            listOf("aerial") to TvSettingIcons.AERIAL,
            listOf("subtitle") to TvSettingIcons.SUBTITLES,
            listOf("text size", "reset text") to TvSettingIcons.TEXT,
            listOf("colour", "glass look", "usual look") to TvSettingIcons.PALETTE,
            listOf("night mode") to TvSettingIcons.SCREENSAVER,
            listOf("pause and rewind") to TvSettingIcons.REWIND,
            listOf("next episode") to KueSettings.Icons.PLAY_NEXT,
            listOf("devices sync", "reload") to TvSettingIcons.SYNC,
            listOf("back up", "backup", "restore", "google drive") to KueSettings.Icons.BACKUP,
            listOf("version", "updates", "about") to TvSettingIcons.UPDATE,
            listOf("problem report") to KueSettings.Icons.DOCUMENT,
            listOf("health check", "checks") to KueSettings.Icons.TICK,
            listOf("permission") to KueSettings.Icons.LOCK,
            listOf("what leaves") to KueSettings.Icons.PRIVACY,
            listOf("storage", "clear space") to TvSettingIcons.STORAGE,
            listOf("quick settings", "picture, sound") to KueSettings.Icons.EQUALISER,
            listOf("to sleep") to KueSettings.Icons.SLEEP,
            listOf("mirroring") to KueSettings.Icons.CAST,
            listOf("guide") to KueSettings.Icons.VIEW_LIST,
            listOf("tv's settings", "all settings") to KueSettings.Icons.GEAR,
            listOf("player") to KueSettings.Icons.VIDEO,
            listOf("apps") to KueSettings.Icons.KUE,
            listOf("spare buttons", "remote") to TvSettingIcons.REMOTE,
            listOf("small tv") to TvSettingIcons.TV,
            listOf("outline") to KueSettings.Icons.BOX,
            listOf("sound") to TvSettingIcons.SOUND,
            listOf("screen") to TvSettingIcons.DISPLAY,
            listOf("language") to KueSettings.Icons.WEB,
            listOf("favourite") to KueSettings.Icons.STAR,
            listOf("categories") to KueSettings.Icons.VIEW_LIST,
            listOf("channel names", "provider's names") to KueSettings.Icons.EDIT,
            listOf("stremio", "add-on") to KueSettings.Icons.FILM,
            listOf("sign in") to KueSettings.Icons.ACCOUNT,
            listOf("provider") to KueSettings.Icons.HUB,
            listOf("add ") to KueSettings.Icons.PLUS,
            listOf("channel", "live tv") to TvSettingIcons.TV,
            listOf("movies", "series") to KueSettings.Icons.FILM,
            listOf("history", "your things") to KueSettings.Icons.THINGS,
        )

    /** The icon by the name of a section; null when its words name nothing known. */
    fun forSection(title: String): String? =
        when (title) {
            "Privacy",
            "VPN on this TV",
            "VPN on this phone" -> KueSettings.Icons.PRIVACY
            "Irish players on the TV" -> SettingsPlan.pages.first { it.name == SettingsPlan.PHONE_TV }.icon
            "Programme reminders" -> KueSettings.Icons.NOTICES
            "Opening",
            "Opening with the TV" -> KueSettings.Icons.PLAY
            "The TV from this phone" -> KueSettings.Icons.CAST
            "Sync with other device" -> TvSettingIcons.SYNC
            "Recordings in Drive" -> KueSettings.Icons.BACKUP
            "History" -> TvSettingIcons.CLOCK
            "The remote's spare buttons" -> TvSettingIcons.REMOTE
            "Channel names and categories" -> KueSettings.Icons.EDIT
            else -> forLabel(title).takeIf { it != KueSettings.Icons.DOT }
        }

    /** The icon for a settings row named [label]; a small dot when its words name nothing known. */
    fun forLabel(label: String): String {
        val l = label.lowercase().trim()
        // "^" marks words that must start the name ("This TV", not "…this TV has Freely").
        for ((words, icon) in byWords) if (
            words.any { w ->
                if (w == "‹") l.startsWith(w) else if (w.startsWith("^")) l.startsWith(w.drop(1)) else l.contains(w)
            }
        )
            return icon
        return KueSettings.Icons.DOT
    }
}
