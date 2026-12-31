// v2026.12.31
package art.kquinn.kuebooks

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Settings: the same eight groups in the same order as every Kue app. */
object SettingsPage {
    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val places =
        listOf(
            KueSettings.Place("account", "Account", null, "Google accounts"),
            KueSettings.Place("app", "KueBooks", "Reading", "Swipe to turn the page"),
            KueSettings.Place("app", "KueBooks", "Reading", "Tap the edges to turn"),
            KueSettings.Place("app", "KueBooks", "Reading", "Volume buttons turn the page"),
            KueSettings.Place("app", "KueBooks", "Reading", "Full screen"),
            KueSettings.Place("app", "KueBooks", "Reading", "Keep the screen on"),
            KueSettings.Place("app", "KueBooks", "Reading aloud", "Speed"),
            KueSettings.Place("app", "KueBooks", "Reading aloud", "Voice"),
            KueSettings.Place("app", "KueBooks", "Covers", "Look up missing covers"),
            KueSettings.Place("app", "KueBooks", "Phone space", "Clear Drive books not read for a month"),
            KueSettings.Place("app", "KueBooks", "Where books come from", "Only books on the shelf"),
            KueSettings.Place("app", "KueBooks", "Where books come from", "Audiobooks from KueSounds"),
            KueSettings.Place("app", "KueBooks", "Where books come from", "Look again now"),
            KueSettings.Place("look", "Look and feel", null, "Theme"),
            KueSettings.Place("look", "Look and feel", null, "Text size"),
            KueSettings.Place("look", "Look and feel", null, "Stronger contrast"),
            KueSettings.Place("notices", "Notifications", null, "Notices"),
            KueSettings.Place("backup", "Backup and sync", null, "Android's own backup"),
            KueSettings.Place("privacy", "Privacy and storage", null, "What leaves this phone"),
            KueSettings.Place("privacy", "Privacy and storage", null, "Device permissions"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueTV"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueSounds"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueVault"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Version"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Check for updates"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Update by itself"),
            KueSettings.Place("help", "Help and about", "Problem report", "Copy problem report"),
            KueSettings.Place("help", "Help and about", "Made with", "Licences"),
        )

    @Composable
    fun Show(onBack: () -> Unit, onAdd: () -> Unit = {}) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        var open by rememberSaveable { mutableStateOf("app") }
        val toggle = { id: String -> open = if (open == id) "" else id }
        var sections by rememberSaveable { mutableStateOf("") }
        val sectionOpen = { id: String -> id in sections.split("\n") }
        // One section open at a time, as in every Kue app.
        val flip = { id: String -> sections = if (sectionOpen(id)) "" else "\n" + id }
        var query by rememberSaveable { mutableStateOf("") }
        var searching by rememberSaveable { mutableStateOf(false) }
        BackHandler(enabled = searching) {
            searching = false
            query = ""
        }
        BackHandler(enabled = !searching, onBack = onBack)
        Column(Modifier.fillMaxSize()) {
            Title("Settings", onBack) {
                KueSettings.SearchButton(searching, look) {
                    searching = !searching
                    if (!searching) query = ""
                }
            }
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (searching)
                    KueSettings.Search(query, places, look, { query = it }, focus = true) { p ->
                        query = ""
                        searching = false
                        open = p.group
                        if (p.section != null && !sectionOpen(p.group + "|" + p.section))
                            flip(p.group + "|" + p.section)
                    }

                // 1. Account: the Google accounts books are read from.
                @Suppress("UNUSED_VARIABLE") val tick = Google.changes
                val accounts = Google.accounts()
                KueSettings.Group(
                    KueSettings.Icons.ACCOUNT,
                    "Account",
                    if (accounts.isEmpty()) "No Google account" else accounts.joinToString(", "),
                    open == "account",
                    look,
                    { toggle("account") },
                ) {
                    KueSettings.Note(
                        "KueBooks only reads each Drive, to find the books and download one when it is opened. Nothing there is changed.",
                        look,
                    )
                    for (a in accounts) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Words(a, 15, modifier = Modifier.weight(1f))
                        KueSettings.CloseButton(look, "Stop using $a", 40.dp) { Google.remove(a) }
                    }
                    Button("Add or sign in again", icon = KueSettings.Icons.PLUS, onClick = onAdd)
                }

                // 2. KueBooks itself. Every automatic rule is one switch for the whole app, on to start.
                val count = Shelf.books.size
                KueSettings.Group(
                    KueSettings.Icons.APP,
                    "KueBooks",
                    if (count == 1) "1 book" else "$count books",
                    open == "app",
                    look,
                    { toggle("app") },
                ) {
                    KueSettings.Section(
                        "Reading",
                        sectionOpen("app|Reading"),
                        look,
                        { flip("app|Reading") },
                        note = if (Shelf.turns) "Pages turn" else "Pages scroll",
                    ) {
                        KueSettings.Toggle("Swipe to turn the page", "Off, the words scroll.", Shelf.turns, look) {
                            Shelf.chooseTurns(it)
                        }
                        ReaderParts.Ways()
                    }
                    KueSettings.Section(
                        "Reading aloud",
                        sectionOpen("app|Reading aloud"),
                        look,
                        { flip("app|Reading aloud") },
                        note = ReaderParts.speedWords(Voice.rate) + ", " + Voice.name(),
                    ) {
                        KueSettings.Note(
                            "Touch the speaker at the top of a book to hear it. It reads on with the screen off.",
                            look,
                        )
                        ReaderParts.Sounds()
                    }
                    KueSettings.Section("Covers", sectionOpen("app|Covers"), look, { flip("app|Covers") }) {
                        KueSettings.Toggle(
                            "Look up missing covers",
                            "An ebook with none inside: its name is sent to Open Library.",
                            Shelf.lookUp,
                            look,
                        ) {
                            Shelf.chooseLookUp(it)
                        }
                    }
                    KueSettings.Section(
                        "Phone space",
                        sectionOpen("app|Phone space"),
                        look,
                        { flip("app|Phone space") },
                        note = (Shelf.downloadedBytes() / 1_000_000).toString() + " MB of Drive books",
                    ) {
                        KueSettings.Toggle(
                            "Clear Drive books not read for a month",
                            "Downloaded again when next opened.",
                            Shelf.tidy,
                            look,
                        ) {
                            Shelf.chooseTidy(it)
                        }
                    }
                    KueSettings.Section(
                        "Where books come from",
                        sectionOpen("app|Where books come from"),
                        look,
                        { flip("app|Where books come from") },
                    ) {
                        KueSettings.Note(
                            "Your Google accounts and phone folders are looked in each time KueBooks opens.",
                            look,
                        )
                        KueSettings.Toggle(
                            "Only books on the shelf",
                            "Letters and other papers are left out, and text files that just describe a book.",
                            Shelf.onlyBooks,
                            look,
                        ) {
                            Shelf.chooseOnlyBooks(it)
                            scope.launch { Shelf.lookInDrive(force = true) }
                        }
                        KueSettings.Toggle(
                            "Audiobooks from KueSounds",
                            Audiobooks.words(),
                            Audiobooks.on,
                            look,
                        ) {
                            scope.launch { Audiobooks.choose(it) }
                        }
                        Button("Look again now", icon = BookIcons.REFRESH) {
                            scope.launch {
                                Shelf.lookInDrive(force = true)
                                Audiobooks.look()
                                Shelf.told = "Up to date."
                            }
                        }
                    }
                }

                // 3. Look and feel
                KueSettings.Group(
                    KueSettings.Icons.LOOK,
                    "Look and feel",
                    "Text size " +
                        (KueSettings.textStep + 1) +
                        " of 5" +
                        if (KueSettings.contrast) " · stronger contrast" else "",
                    open == "look",
                    look,
                    { toggle("look") },
                ) {
                    KueSettings.Choices("Theme", KueSettings.THEMES, KueSettings.theme, look) {
                        KueSettings.chooseTheme(it)
                    }
                    KueSettings.Scale("Text size", 5, KueSettings.textStep, look) { KueSettings.chooseTextStep(it) }
                    KueSettings.Toggle(
                        "Stronger contrast",
                        "Fainter words made stronger.",
                        KueSettings.contrast,
                        look,
                    ) {
                        KueSettings.chooseContrast(it)
                    }
                }

                // 4. Notifications
                val allowed =
                    Build.VERSION.SDK_INT < 33 ||
                        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
                            PackageManager.PERMISSION_GRANTED
                KueSettings.Group(
                    KueSettings.Icons.NOTICES,
                    "Notifications",
                    "Notices: " + if (allowed) "on" else "off",
                    open == "notices",
                    look,
                    { toggle("notices") },
                ) {
                    KueSettings.Toggle("Notices", "When a new KueBooks is on.", allowed, look) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                }

                // 5. Backup and sync
                KueSettings.Group(
                    KueSettings.Icons.BACKUP,
                    "Backup and sync",
                    "Kept by Android's own backup",
                    open == "backup",
                    look,
                    { toggle("backup") },
                ) {
                    KueSettings.Note(
                        "Android's own backup keeps your shelf, where you are in each book, your highlights, notes and bookmarks, and these settings, and brings them back on a new phone. The books themselves stay where they are.",
                        look,
                    )
                }

                // 6. Privacy and storage
                KueSettings.Group(
                    KueSettings.Icons.PRIVACY,
                    "Privacy and storage",
                    if (Shelf.lookUp) "Names of ebooks with no cover, and what you look up"
                    else "Only what you look up",
                    open == "privacy",
                    look,
                    { toggle("privacy") },
                ) {
                    KueSettings.Note(
                        "There is no KueBooks server. Books come straight from your Drive to this phone, and KueBooks checks for a newer KueBooks. The title and author of an ebook with no cover inside go to Open Library, to find one: a switch in KueBooks, Covers. A book shared from Kindle or Audible has its link followed at Amazon, to open it there. Free books come straight from Project Gutenberg, and a library's from the address you added; its password is kept locked on this phone and goes nowhere else. Who's who and the story so far are worked out on this phone. Words you pick out go to Wiktionary for Meaning and to Google for Translate, only when you ask. A reading voice marked \"needs the internet\" is sent the words it reads; the others work on the phone. Scanned pages are read on the phone by a part of Google Play, which may tell Google how well it worked, never what the page says. What you read, highlight and write stays on this phone.",
                        look,
                    )
                    Button("Device permissions") { KueSettings.openPermissions(context) }
                }

                // 7. Your Kue apps
                KueSettings.Group(
                    KueSettings.Icons.KUE,
                    "Your Kue apps",
                    KueSettings.appsLine(LocalContext.current),
                    open == "kue",
                    look,
                    { toggle("kue") },
                ) {
                    KueSettings.KueApps(context.packageName, look)
                }

                // 8. Help and about
                KueSettings.Group(
                    KueSettings.Icons.HELP,
                    "Help and about",
                    "Version " + BuildConfig.VERSION_NAME,
                    open == "help",
                    look,
                    { toggle("help") },
                ) {
                    KueSettings.Section(
                        "Version and updates",
                        sectionOpen("help|Version and updates"),
                        look,
                        { flip("help|Version and updates") },
                    ) {
                        KueSettings.Fact("Version", BuildConfig.VERSION_NAME, look)
                        if (!BuildConfig.STORE)
                            Button("Check for updates") {
                                scope.launch {
                                    Shelf.told = Updates.updateByHand(context) { Updates.doing = it }
                                    Updates.doing = ""
                                }
                            }
                        if (!BuildConfig.STORE) {
                            UpdateSwitch(look)
                            if (!Updates.mayReopen(context))
                                Button("Open again by itself after updating") { Updates.openReopenPermission(context) }
                        }
                    }
                    KueSettings.Section(
                        "Problem report",
                        sectionOpen("help|Problem report"),
                        look,
                        { flip("help|Problem report") },
                    ) {
                        Button("Copy problem report") {
                            val clip = context.getSystemService(ClipboardManager::class.java)
                            clip?.setPrimaryClip(ClipData.newPlainText("KueBooks report", Report.text()))
                            Shelf.told = "Report copied. Paste it where you want to send it."
                        }
                    }
                    KueSettings.Section(
                        "Made with",
                        sectionOpen("help|Made with"),
                        look,
                        { flip("help|Made with") },
                    ) {
                        KueSettings.Note(
                            "Letters: Poppins, Literata, Atkinson Hyperlegible, Lexend and OpenDyslexic, under the SIL Open Font Licence. Comics packed as RAR, 7z or tar: libarchive, under the BSD licence. The rest of what it stands on: AndroidX, Kotlin, OkHttp and Gson, under the Apache Licence 2.0. Meanings: Wiktionary, CC BY-SA. Free books: Project Gutenberg. Covers: Open Library.",
                            look,
                        )
                    }
                }
            }
        }
    }
}
