// v2026.12.26
package art.kquinn.kuetv

// One list of subjects, each a page of panels that are always open, each panel saying how it is set now and what can be
// done. No groups inside groups, nothing folded away.

/**
 * Where every setting lives. The settings are drawn in sections named by a part and a title; this decides which page
 * each section shows on, and in what order.
 */
internal object SettingsPlan {
    /** A page of Settings: its name, its icon, and whether it is only on the TV or only on the phone. */
    class Page(val name: String, val icon: String, val tvOnly: Boolean = false, val phoneOnly: Boolean = false)

    const val PROVIDER = "Provider"
    const val CHANNELS = "Channels and guide"
    const val WATCHING = "Watching"
    const val RECORDING = "Recording"
    const val PHONE_TV = "Phone and TV"
    const val MOVIES = "Movies and series"
    const val THIS_TV = "This TV"
    const val LOOK = "Look and feel"
    const val BACKUP = "Backup"
    const val VPN = "VPN"
    const val YOURS = "Your things"
    const val HELP = "Help and about"

    private const val SCREEN = "M3 5h18v12H3zM10 8.5l5 2.5-5 2.5zM8 20.5h8"
    private const val RECORD = "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 8.5a3.5 3.5 0 1 0 0 7a3.5 3.5 0 1 0 0-7"
    private const val FILM = "M4 5h16v14H4zM8 5v14M16 5v14M4 9.5h4M4 14.5h4M16 9.5h4M16 14.5h4"
    private const val BOTH = "M3 5h13v9H3zM7 18h5M18.5 9H21v10h-5v-3"

    /** The pages in the order they are listed: what is used most, first. */
    val pages =
        listOf(
            Page(WATCHING, SCREEN),
            Page(CHANNELS, KueSettings.Icons.STAR),
            Page(PROVIDER, KueSettings.Icons.HUB),
            Page(RECORDING, RECORD),
            Page(MOVIES, FILM),
            Page(PHONE_TV, BOTH),
            Page(THIS_TV, KueSettings.Icons.GEAR, tvOnly = true),
            Page(LOOK, KueSettings.Icons.LOOK),
            Page(YOURS, KueSettings.Icons.ACCOUNT),
            Page(BACKUP, KueSettings.Icons.BACKUP),
            Page(VPN, KueSettings.Icons.PRIVACY),
            Page(HELP, KueSettings.Icons.HELP),
        )

    /** "Start": the controls for KueTV opening with the TV (on the TV) and for the TV from the phone. */
    const val START = "Start"
    /** The parts once on the first page of Settings: reminders, privacy and permissions, the other Kue apps. */
    const val REMINDERS = "Reminders"
    const val ABOUT = "About"
    /** The channels' own player apps, by country: the longest list on This TV, so the last. */
    const val PLAYER_APPS = "Player apps"

    /** Which old parts draw onto [page], in order. */
    fun sources(page: String, phone: Boolean): List<String> =
        when (page) {
            PROVIDER -> listOf("Your channels")
            CHANNELS -> listOf("Your channels")
            WATCHING -> listOf("Watching")
            RECORDING -> listOf("Your channels", "Backup and sync")
            PHONE_TV -> if (phone) listOf(START, "Backup and sync") else listOf("Backup and sync")
            MOVIES -> listOf("Movies and series")
            THIS_TV -> listOf(START, "This TV", "Watching", PLAYER_APPS)
            LOOK -> listOf("Look and feel")
            BACKUP -> listOf("Backup and sync")
            YOURS -> listOf("Your things", REMINDERS)
            HELP -> listOf("Help and about", ABOUT)
            else -> listOf(page)
        }

    /** The page a section shows on, by its part. */
    fun place(part: String, section: String): String =
        when (part) {
            "Your channels" ->
                when (section) {
                    "Switch provider",
                    "Also in your lists",
                    "This provider" -> PROVIDER
                    "Recording" -> RECORDING
                    else -> CHANNELS
                }
            "Backup and sync" ->
                when (section) {
                    "Recordings in Drive" -> RECORDING
                    "Sync with other device",
                    "Keep in step" -> PHONE_TV
                    else -> BACKUP
                }
            "Watching" -> if (section == "The remote's spare buttons") THIS_TV else WATCHING
            "Movies and series" -> MOVIES
            "This TV",
            PLAYER_APPS -> THIS_TV
            "Look and feel" -> LOOK
            "Help and about",
            ABOUT -> HELP
            "Your things",
            REMINDERS -> YOURS
            START -> if (section == "Opening with the TV") THIS_TV else PHONE_TV
            else -> part
        }
}
