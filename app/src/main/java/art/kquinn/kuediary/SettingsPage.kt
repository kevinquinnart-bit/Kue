// v2026.12.31
package art.kquinn.kuediary

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import java.time.LocalDate
import kotlinx.coroutines.launch

/** Settings: the same eight groups in the same order as every Kue app. */
object SettingsPage {
    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val places =
        listOf(
            KueSettings.Place("account", "Account", null, "No account needed"),
            KueSettings.Place("app", "KueDiary", "Diaries", "Family, work and other diaries"),
            KueSettings.Place("app", "KueDiary", "Diaries", "Colours"),
            KueSettings.Place("app", "KueDiary", "Diaries", "Default reminders"),
            KueSettings.Place("app", "KueDiary", "Dates and times", "Start of the week"),
            KueSettings.Place("app", "KueDiary", "Dates and times", "Clock"),
            KueSettings.Place("app", "KueDiary", "Dates and times", "Week numbers"),
            KueSettings.Place("app", "KueDiary", "Dates and times", "Time zone"),
            KueSettings.Place("app", "KueDiary", "Dates and times", "Another place's time"),
            KueSettings.Place("app", "KueDiary", "Dates and times", "Bank holidays"),
            KueSettings.Place("app", "KueDiary", "Dates and times", "Another calendar's dates"),
            KueSettings.Place("app", "KueDiary", "What shows", "Pictures"),
            KueSettings.Place("app", "KueDiary", "What shows", "Daylight on the page"),
            KueSettings.Place("app", "KueDiary", "What shows", "Short entries as tall as half an hour"),
            KueSettings.Place("app", "KueDiary", "What shows", "Finished tasks"),
            KueSettings.Place("app", "KueDiary", "What shows", "Invites you said no to"),
            KueSettings.Place("app", "KueDiary", "What shows", "Say what's due again"),
            KueSettings.Place("app", "KueDiary", "What shows", "A new entry lasts"),
            KueSettings.Place("app", "KueDiary", "Invites and video calls", "When an invite is opened"),
            KueSettings.Place("app", "KueDiary", "Invites and video calls", "Your email"),
            KueSettings.Place("app", "KueDiary", "Invites and video calls", "Video calls"),
            KueSettings.Place("app", "KueDiary", "Quick words", "Quick replies"),
            KueSettings.Place("app", "KueDiary", "Weather", "Your town"),
            KueSettings.Place("app", "KueDiary", "Phone calendar", "Share with other apps"),
            KueSettings.Place("notices", "Notifications", null, "Entries"),
            KueSettings.Place("notices", "Notifications", null, "Tasks"),
            KueSettings.Place("notices", "Notifications", null, "Late tasks"),
            KueSettings.Place("notices", "Notifications", null, "The day ahead"),
            KueSettings.Place("notices", "Notifications", null, "Tomorrow, the night before"),
            KueSettings.Place("notices", "Notifications", null, "Learn how long I take to go"),
            KueSettings.Place("backup", "Backup and sync", null, "Taken off lately"),
            KueSettings.Place("app", "KueDiary", "Journal", "Lock the journal and Mindfulness"),
            KueSettings.Place("app", "KueDiary", "Daily", "Your star sign"),
            KueSettings.Place("app", "KueDiary", "Phone calendar", "Show the diary on the home screen"),
            KueSettings.Place("app", "KueDiary", null, "Bring in from Google and other calendars"),
            KueSettings.Place("app", "KueDiary", "Your calendar app", "Make KueDiary the calendar"),
            KueSettings.Place("backup", "Backup and sync", null, "Save a backup"),
            KueSettings.Place("backup", "Backup and sync", null, "Restore from a backup"),
            KueSettings.Place("backup", "Backup and sync", null, "Copies kept on this phone"),
            KueSettings.Place("look", "Look and feel", null, "Text size"),
            KueSettings.Place("look", "Look and feel", null, "Leather cover"),
            KueSettings.Place("look", "Look and feel", null, "Cover colour"),
            KueSettings.Place("look", "Look and feel", null, "Name on the cover"),
            KueSettings.Place("look", "Look and feel", null, "Theme"),
            KueSettings.Place("look", "Look and feel", null, "Handwriting"),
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
        ) + Daily.PARTS.map { (_, name) -> KueSettings.Place("app", "KueDiary", "Daily", name) }

    @Composable
    fun Show(onBack: () -> Unit, onImport: () -> Unit, onGone: () -> Unit) {
        val context = LocalContext.current
        val activity = context as? FragmentActivity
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

                // 1. Account: nothing to sign in to.
                KueSettings.Group(
                    KueSettings.Icons.ACCOUNT,
                    "Account",
                    "No account needed",
                    open == "account",
                    look,
                    { toggle("account") },
                ) {
                    KueSettings.Note("KueDiary needs no account.", look)
                }

                // 2. KueDiary itself.
                var calendarOk by remember { mutableStateOf(PhoneCalendar.allowed(context)) }
                val askCalendar =
                    androidx.activity.compose.rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestMultiplePermissions()
                    ) {
                        calendarOk = PhoneCalendar.allowed(context)
                        if (calendarOk) Diary.mirrorNow()
                    }
                KueSettings.Group(
                    KueSettings.Icons.APP,
                    "KueDiary",
                    Diary.live.size.let { "$it " + if (it == 1) "entry" else "entries" },
                    open == "app",
                    look,
                    { toggle("app") },
                ) {
                    // Bringing in from Google and elsewhere.
                    Button(
                        "Bring in from Google and other calendars",
                        main = true,
                        icon = KueSettings.Icons.CALENDAR,
                        onClick = onImport,
                    )
                    KueSettings.Section(
                        "Diaries",
                        sectionOpen("app|Diaries"),
                        look,
                        { flip("app|Diaries") },
                        note = Shelf.volumes.size.toString(),
                    ) {
                        WaysPage.Diaries()
                    }
                    KueSettings.Section(
                        "Dates and times",
                        sectionOpen("app|Dates and times"),
                        look,
                        { flip("app|Dates and times") },
                    ) {
                        WaysPage.Dates()
                    }
                    KueSettings.Section(
                        "What shows",
                        sectionOpen("app|What shows"),
                        look,
                        { flip("app|What shows") },
                    ) {
                        WaysPage.Shows()
                    }
                    KueSettings.Section(
                        "Invites and video calls",
                        sectionOpen("app|Invites and video calls"),
                        look,
                        { flip("app|Invites and video calls") },
                    ) {
                        WaysPage.Asked()
                    }
                    KueSettings.Section(
                        "Quick words",
                        sectionOpen("app|Quick words"),
                        look,
                        { flip("app|Quick words") },
                    ) {
                        WaysPage.Quick()
                    }
                    KueSettings.Section(
                        "Weather",
                        sectionOpen("app|Weather"),
                        look,
                        { flip("app|Weather") },
                        note = if (Sky.place == null) "Off" else "On",
                    ) {
                        WaysPage.Weather()
                    }
                    KueSettings.Section(
                        "Journal",
                        sectionOpen("app|Journal"),
                        look,
                        { flip("app|Journal") },
                        note = if (Lock.on) "Locked" else "",
                    ) {
                        KueSettings.Toggle(
                            "Lock the journal and Mindfulness",
                            "Fingerprint, face or your phone's PIN.",
                            Lock.on,
                            look,
                        ) { want ->
                            activity?.let { Lock.choose(it, want) { said -> Diary.told = said } }
                        }
                    }
                    KueSettings.Section(
                        "Daily",
                        sectionOpen("app|Daily"),
                        look,
                        { flip("app|Daily") },
                        note = if (Daily.any) Daily.on.size.toString() + " on" else "Off",
                    ) {
                        DailyPage.Switches()
                    }
                    // KueDiary as the phone's calendar app.
                    KueSettings.Section(
                        "Your calendar app",
                        sectionOpen("app|Your calendar app"),
                        look,
                        { flip("app|Your calendar app") },
                    ) {
                        KueSettings.Note("When Android asks which calendar app, pick KueDiary, then Always.", look)
                        val others =
                            listOf(
                                    "com.google.android.calendar" to "Google Calendar",
                                    "com.samsung.android.calendar" to "Samsung Calendar",
                                    "com.microsoft.office.outlook" to "Outlook",
                                )
                                .filter { (pkg, _) ->
                                    runCatching { context.packageManager.getPackageInfo(pkg, 0) }.isSuccess
                                }
                        if (others.isNotEmpty()) {
                            KueSettings.Note("Another one opening instead? Tap it, then Open by default › Clear.", look)
                            for ((pkg, name) in others) Button(
                                "$name: open by default",
                                icon = KueSettings.Icons.CHEVRON,
                            ) {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$pkg"))
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                        }
                    }
                    KueSettings.Section(
                        "Phone calendar",
                        sectionOpen("app|Phone calendar"),
                        look,
                        { flip("app|Phone calendar") },
                        note = if (calendarOk && Ways.share) "On" else "Off",
                    ) {
                        KueSettings.Toggle(
                            "Share with other apps",
                            "KuePhone and other calendar apps can show your diary.",
                            Ways.share,
                            look,
                        ) {
                            Ways.chooseShare(it)
                        }
                        if (!Ways.share) {}
                        else if (calendarOk) KueSettings.Fact("Show the diary on the home screen", "On", look)
                        else
                            Button(
                                "Show the diary on the home screen",
                                main = true,
                                icon = KueSettings.Icons.CALENDAR,
                            ) {
                                askCalendar.launch(PhoneCalendar.PERMISSIONS)
                            }
                        KueSettings.Note(
                            "Seeing things twice in KuePhone? Hold the dashboard, tap Calendars and switch Google's off.",
                            look,
                        )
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
                    KueSettings.Choices("Theme", Book.THEMES, Book.theme, look) { Book.chooseTheme(it) }
                    KueSettings.Toggle("Leather cover", "Opens like a book.", Book.covered, look) {
                        Book.chooseCovered(it)
                    }
                    if (Book.covered) {
                        Cover.Colours()
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Words("Name on the cover", 15)
                            Cover.Name(Book.name) { Book.chooseName(it) }
                        }
                    }
                    KueSettings.Toggle("Handwriting", "For what you write.", Book.hand, look) { Book.chooseHand(it) }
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
                    KueSettings.Toggle("Notices", "Android's own switch for all of them.", allowed, look) {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    }
                    if (allowed) WaysPage.Notes()
                }

                // 5. Backup and sync
                val saveTo =
                    androidx.activity.compose.rememberLauncherForActivityResult(
                        ActivityResultContracts.CreateDocument("text/calendar")
                    ) { uri ->
                        if (uri == null) return@rememberLauncherForActivityResult
                        val ok = runCatching {
                            context.contentResolver.openOutputStream(uri)?.use {
                                it.write(Diary.backupText().toByteArray())
                            }
                        }
                            .isSuccess
                        Diary.told = if (ok) "Backup saved" else "The backup couldn't be saved there"
                    }
                val openFrom =
                    androidx.activity.compose.rememberLauncherForActivityResult(
                        ActivityResultContracts.OpenDocument()
                    ) { uri ->
                        if (uri == null) return@rememberLauncherForActivityResult
                        val text = runCatching {
                            context.contentResolver.openInputStream(uri)?.use {
                                it.readBytes().toString(Charsets.UTF_8)
                            }
                        }
                            .getOrNull()
                        Diary.told =
                            if (text == null) "That file couldn't be read"
                            else
                                Diary.restore(text).let { n ->
                                    if (n == 0) "There were no entries in it" else "$n entries put back"
                                }
                    }
                val kept = remember(Diary.events) { Diary.kept() }
                KueSettings.Group(
                    KueSettings.Icons.BACKUP,
                    "Backup and sync",
                    kept.size.toString() + (if (kept.size == 1) " copy" else " copies") + " kept on this phone",
                    open == "backup",
                    look,
                    { toggle("backup") },
                ) {
                    KueSettings.Note(
                        "A copy is kept on this phone each day, the last 14. Save a backup to keep one somewhere else. Your journal and Mindfulness are in it, and anyone with the file can read them. Tickets and files kept with an entry are not.",
                        look,
                    )
                    Button("Save a backup", main = true, icon = KueSettings.Icons.BACKUP) {
                        val save = { saveTo.launch("KueDiary " + LocalDate.now() + ".ics") }
                        // The backup has the journal in it, so a locked journal asks first.
                        if (Lock.on && activity != null) Lock.ask(activity, "Save a backup") { ok -> if (ok) save() }
                        else save()
                    }
                    Button("Restore from a backup", icon = KueSettings.Icons.CALENDAR) {
                        openFrom.launch(
                            arrayOf(
                                "text/calendar",
                                "application/ics",
                                "text/x-vcalendar",
                                "application/octet-stream",
                                "*/*",
                            )
                        )
                    }
                    Button("Taken off lately", icon = KueSettings.Icons.BIN, onClick = onGone)
                    for (f in kept.take(5)) Button(
                        "Put back the copy from " + f.name.removePrefix("KueDiary ").removeSuffix(".ics")
                    ) {
                        Diary.told = Diary.restore(f.readText()).let { n -> "$n entries put back" }
                    }
                }

                // 6. Privacy and storage
                KueSettings.Group(
                    KueSettings.Icons.PRIVACY,
                    "Privacy and storage",
                    "Your diary stays on this phone",
                    open == "privacy",
                    look,
                    { toggle("privacy") },
                ) {
                    KueSettings.Note(
                        "Your diary and journal stay on this phone and go only where you save a backup. On this day and birthdays come from Wikipedia; nothing you write is sent. If you choose a town for the weather, only that place, to about a kilometre, goes to Norway's weather service. A photographed letter is read on the phone. When you speak, your phone's own speech service writes it down, on the phone where it can. No recording is kept.",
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
                                    Diary.told = Updates.updateByHand(context) { Updates.doing = it }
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
                            clip?.setPrimaryClip(ClipData.newPlainText("KueDiary report", Report.text(context)))
                            Diary.told = "Report copied. Paste it where you want to send it."
                        }
                    }
                }
            }
        }
    }
}
