// v2026.12.31
package art.kquinn.kuetv

/**
 * Search all settings: every part, section and setting in KueTV's Settings, so typing a word finds where it lives. A
 * new setting needs a line here too. [page] is the Settings part ("" for one of the groups on the first page), [fold]
 * the section inside it or, for a group, the group's name; [label] the setting's own name.
 */
internal object SettingsIndex {
    class Entry(val page: String, val fold: String?, val label: String) {
        /** Where it is, as the screen shows it: "Watching › Subtitles". */
        val trail: String
            get() = listOf(page, fold).filter { !it.isNullOrBlank() }.joinToString(" › ")
    }

    /** Shown only to those whose lists have channels in both. */
    const val IRISH = "Irish versions first"

    val all =
        listOf(
            Entry("Your things", null, "Your things"),
            Entry("Your things", "History", "History"),
            Entry("Your things", "History", "Clear history"),
            Entry("Your things", "Profiles", "Profiles"),
            Entry("Your things", "Profiles", "Add a profile"),
            Entry("Your things", "Profiles", "Add a kids profile"),
            Entry("Your things", "Profiles", "Switch profile"),
            Entry("Your things", "Profiles", "PIN"),
            Entry("Provider", "Switch provider", "Switch provider"),
            Entry("Provider", "Also in your lists", "Also in your lists"),
            Entry("Provider", "This provider", "Change provider details"),
            Entry("Provider", "This provider", "Add another provider"),
            Entry("Provider", "This provider", "Reload channels and movies"),
            Entry("Provider", "This provider", "Subscription"),
            Entry("Provider", "This provider", "DNS server"),
            Entry("Channels and guide", "Channel names and categories", IRISH),
            Entry("Channels and guide", "Channel names and categories", "Tidy channel names"),
            Entry("Channels and guide", "Channel names and categories", "Categories: show, hide and order"),
            Entry("Channels and guide", "Free channels", "Free channels"),
            Entry("Channels and guide", "Free channels", "Free channel lists"),
            Entry("Channels and guide", "TV guide", "TV guide"),
            Entry("Channels and guide", "TV guide", "Guide times"),
            Entry("Channels and guide", "Free TV guides", "Free TV guides"),
            Entry("Channels and guide", "Free TV guides", "Add a guide by its web address"),
            Entry("Channels and guide", "Favourites", "Favourites"),
            Entry("Channels and guide", "Favourites", "Favourite channels"),
            Entry("Channels and guide", "Favourites", "Favourite movies"),
            Entry("Channels and guide", "Favourites", "Favourite series"),
            Entry("Backup", "Google Drive", "Google Drive"),
            Entry("Backup", "Google Drive", "Sign out of Google Drive"),
            Entry("Backup", "Google Drive", "Sign in to Google Drive"),
            Entry("Backup", "Backup", "Backup"),
            Entry("Backup", "Backup", "Back up now"),
            Entry("Backup", "Backup", "Back up by itself"),
            Entry("Backup", "Backup", "Restore from Google Drive"),
            Entry("Phone and TV", "Sync with other device", "Sync with other device"),
            Entry("Phone and TV", "Sync with other device", "Keep in step"),
            Entry("Movies and series", null, "Movies and series"),
            Entry("Movies and series", "Accounts", "Add-ons account"),
            Entry("Movies and series", "Accounts", "Nuvio account"),
            Entry("Movies and series", "Accounts", "Stremio account"),
            Entry("Movies and series", "Add-ons", "My add-ons"),
            Entry("Movies and series", "Add-ons", "Add an add-on or channel list by its link"),
            Entry("Watching", null, "Watching"),
            Entry("Watching", "Subtitles", "Subtitles"),
            Entry("Watching", "Subtitles", "Make missing subtitles"),
            Entry("Watching", "Subtitles", "Subtitles for cloud recordings"),
            Entry("Watching", "Subtitles", "Subtitle language"),
            Entry("Watching", "Subtitles", "Subtitle size"),
            Entry("Watching", "Subtitles", "Subtitle colour"),
            Entry("Watching", "Subtitles", "Subtitle background"),
            Entry("Watching", "Subtitles", "Subtitle position"),
            Entry("Watching", "Live TV", "Live TV"),
            Entry("Watching", "Live TV", "When KueTV opens"),
            Entry("Watching", "Live TV", "Pause and rewind live TV"),
            Entry("Watching", "Live TV", "Play the next episode by itself"),
            Entry("Watching", "Live TV", "Catch-up plays"),
            Entry("Watching", "Live TV", "Small TV while browsing"),
            Entry("Watching", "Live TV", "Sounds as you move around"),
            Entry("This TV", "The remote's spare buttons", "The remote's spare buttons"),
            Entry("Watching", "Sound and picture", "Sound and picture"),
            Entry("Watching", "Sound and picture", "Surround sound"),
            Entry("Watching", "Sound and picture", "Night mode"),
            Entry("Watching", "Sound and picture", "Sound to suit what's on"),
            Entry("Watching", "Sound and picture", "Picture to suit what's on"),
            Entry("Watching", "Sound and picture", "Volume boost"),
            Entry("Watching", "Sound and picture", "Picture quality"),
            Entry("Watching", "Sound and picture", "Player"),
            Entry("Watching", "Sound and picture", "VLC smooths combed lines"),
            Entry("Watching", "Sound and picture", "Match the TV to the movie"),
            Entry("Watching", "Screen", "Screen"),
            Entry("Watching", "Screen", "Text size"),
            Entry("Watching", "Screen", "Reset text size, subtitles and small TV"),
            Entry("Watching", "Screen", "Small picture when you leave KueTV"),
            Entry("Look and feel", null, "Look and feel"),
            Entry("Look and feel", "Language", "Language"),
            Entry("Look and feel", "Opening", "Opening animation"),
            Entry("Look and feel", "Colours", "Style"),
            Entry("Look and feel", "Colours", "Colour scheme"),
            Entry("Look and feel", "Colours", "Colours"),
            Entry("Look and feel", "Colours", "Highlight colour"),
            Entry("Look and feel", "Colours", "Outline round what the remote is on"),
            Entry("Look and feel", "Colours", "Glass look"),
            Entry("Look and feel", "Colours", "Back to the usual look"),
            Entry("This TV", null, "This TV"),
            Entry("This TV", "Aerial TV", "Aerial TV"),
            Entry("This TV", "Aerial TV", "Watch aerial TV"),
            Entry("This TV", "Aerial TV", "Aerial set-up"),
            Entry("This TV", "Aerial TV", "Offer aerial TV when the internet goes"),
            Entry("This TV", "Aerial TV", "Aerial channel list"),
            Entry("This TV", "Aerial TV", "Your own aerial numbers"),
            Entry("This TV", "Aerial TV", "The aerial channels"),
            Entry("This TV", "Where this TV is", "Where this TV is"),
            Entry("This TV", "Where this TV is", "Your town"),
            Entry("This TV", "Quick settings", "Quick settings"),
            Entry("This TV", "Quick settings", "Picture, sound and sleep timer"),
            Entry("This TV", "Quick settings", "Put the TV to sleep"),
            Entry("This TV", "Quick settings", "Display mirroring"),
            Entry("This TV", "Quick settings", "The TV's inputs"),
            Entry("This TV", "Quick settings", "The TV's programme guide"),
            Entry("This TV", "The TV's settings", "The TV's settings"),
            Entry("This TV", "The TV's settings", "All settings"),
            Entry("This TV", "The TV's settings", "Get more apps"),
            Entry("This TV", "Storage", "Storage"),
            Entry("This TV", "Storage", "Clear space"),
            Entry("This TV", "Apps on this TV, biggest first", "Apps on this TV, biggest first"),
            Entry("This TV", "Channel player apps", "Channel player apps"),
            Entry("This TV", "Channel player apps", "Stop adding"),
            Entry("Help and about", null, "Help and about"),
            Entry("Help and about", "Checks", "Health check"),
            Entry("Help and about", "Checks", "Problem report"),
            Entry("Help and about", "Version and updates", "About and updates"),
            Entry("Help and about", "Version and updates", Prepared.LABEL),
            Entry("Help and about", "Version and updates", UpdateSwitch.ON_A_PHONE),
            Entry("VPN", null, "VPN"),
            Entry("VPN", null, PhoneLink.NAME),
            Entry("Your things", "Programme reminders", "Programme reminders"),
            Entry("Help and about", "Privacy", "Permissions"),
            Entry("Help and about", "Privacy", "What leaves this TV"),
            Entry("Help and about", "Your Kue apps", "KueSounds"),
            Entry("Help and about", "Your Kue apps", "KueVault"),
            Entry("Provider", null, "Provider"),
            Entry("Channels and guide", null, "Channels and guide"),
            Entry("Backup", null, "Backup"),
            Entry("Recording", null, "Recording"),
            Entry("Recording", "Recording", "Record on"),
            Entry("Recording", "Recording", "Cloud recorder link"),
            Entry("Recording", "Recordings in Drive", "Recordings in Drive"),
            Entry("Recording", "Recordings in Drive", "Keep recordings for"),
            Entry("Phone and TV", null, "Phone and TV"),
            Entry("Phone and TV", "The TV from this phone", "Put the TV to sleep"),
            Entry("Phone and TV", "The TV from this phone", "Search the TV by voice"),
            Entry("Phone and TV", "The TV from this phone", "Make the TV open KueTV"),
            Entry("This TV", "Opening with the TV", "Opens with the TV"),
            Entry("Help and about", "Your Kue apps", "Your Kue apps"),
        )

    /** The settings whose name, section or part hold every word typed, best first: the name itself before the trail. */
    fun find(typed: String): List<Entry> {
        val words = typed.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        return all.filter { e ->
                val text = (e.label + " " + e.trail).lowercase()
                words.all { it in text }
            }
            .sortedBy { e -> if (words.all { it in e.label.lowercase() }) 0 else 1 }
            .take(30)
    }
}
