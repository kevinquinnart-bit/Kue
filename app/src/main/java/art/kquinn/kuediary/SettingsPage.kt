package art.kquinn.kuediary

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// v0.1 (21 December 2026): the first KueDiary.

/** Settings: the same eight groups in the same order as every Kue app. */
object SettingsPage {
    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val places = listOf(
        KueSettings.Place("account", "Account", null, "No account needed"),
        KueSettings.Place("app", "KueDiary", "Phone calendar", "Show the diary on the home screen"),
        KueSettings.Place("backup", "Backup and sync", null, "Save a backup"),
        KueSettings.Place("backup", "Backup and sync", null, "Restore from a backup"),
        KueSettings.Place("backup", "Backup and sync", null, "Copies kept on this phone"),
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
        KueSettings.Place("help", "Help and about", "Report for Claude", "Copy report for Claude"),
    )

    @Composable
    fun Show(onBack: () -> Unit) {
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
        BackHandler(enabled = searching) { searching = false; query = "" }
        BackHandler(enabled = !searching, onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Title("Settings", onBack) { KueSettings.SearchButton(searching, look) { searching = !searching; if (!searching) query = "" } }
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (searching) KueSettings.Search(query, places, look, { query = it }, focus = true) { p ->
                    query = ""
                    searching = false
                    open = p.group
                    if (p.section != null && !sectionOpen(p.group + "|" + p.section)) flip(p.group + "|" + p.section)
                }

                // 1. Account: nothing to sign in to.
                KueSettings.Group(KueSettings.Icons.ACCOUNT, "Account", "No account needed", open == "account", look, { toggle("account") }) {
                    KueSettings.Note("KueDiary needs no account and sends nothing anywhere.", look)
                }

                // 2. KueDiary itself.
                var calendarOk by remember { mutableStateOf(PhoneCalendar.allowed(context)) }
                val askCalendar = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()) {
                    calendarOk = PhoneCalendar.allowed(context)
                    if (calendarOk) Diary.mirrorNow()
                }
                KueSettings.Group(KueSettings.Icons.APP, "KueDiary", Diary.live.size.toString() + " entries", open == "app", look, { toggle("app") }) {
                    KueSettings.Section("Phone calendar", sectionOpen("app|Phone calendar"), look, { flip("app|Phone calendar") }, note = if (calendarOk) "On" else "Off") {
                        KueSettings.Note("KueDiary keeps a copy of your diary in a calendar of its own on this phone, with no Google account. KuePhone's card, reminders and any calendar app show it from there.", look)
                        if (calendarOk) KueSettings.Fact("Show the diary on the home screen", "On", look)
                        else Button("Show the diary on the home screen", main = true, icon = KueSettings.Icons.CALENDAR) { askCalendar.launch(PhoneCalendar.PERMISSIONS) }
                        KueSettings.Note("In KuePhone, Settings › Kue card › Calendars: switch your Google calendars off to see only KueDiary.", look)
                    }
                }

                // 3. Look and feel
                KueSettings.Group(
                    KueSettings.Icons.LOOK, "Look and feel",
                    "Text size " + (KueSettings.textStep + 1) + " of 5" + if (KueSettings.contrast) " · stronger contrast" else "",
                    open == "look", look, { toggle("look") },
                ) {
                    KueSettings.Scale("Text size", 5, KueSettings.textStep, look) { KueSettings.chooseTextStep(it) }
                    KueSettings.Toggle("Stronger contrast", "Grey writing drawn nearly white, easier to read.", KueSettings.contrast, look) { KueSettings.chooseContrast(it) }
                }

                // 4. Notifications
                val allowed = android.os.Build.VERSION.SDK_INT < 33 ||
                    context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
                KueSettings.Group(KueSettings.Icons.NOTICES, "Notifications", "Notices: " + if (allowed) "on" else "off", open == "notices", look, { toggle("notices") }) {
                    KueSettings.Toggle("Notices", "When a new KueDiary is on.", allowed, look) {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                }

                // 5. Backup and sync
                val saveTo = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/calendar")) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    val ok = runCatching { context.contentResolver.openOutputStream(uri)?.use { it.write(Diary.backupText().toByteArray()) } }.isSuccess
                    Diary.told = if (ok) "Backup saved" else "The backup couldn't be saved there"
                }
                val openFrom = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri == null) return@rememberLauncherForActivityResult
                    val text = runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
                    Diary.told = if (text == null) "That file couldn't be read" else Diary.restore(text).let { n -> if (n == 0) "There were no entries in it" else "$n entries put back" }
                }
                val kept = remember(Diary.events) { Diary.kept() }
                KueSettings.Group(KueSettings.Icons.BACKUP, "Backup and sync", kept.size.toString() + " copies kept on this phone", open == "backup", look, { toggle("backup") }) {
                    KueSettings.Note("A copy of the diary is kept on this phone each day, the last 14. Save a backup to your Google Drive, OneDrive, Dropbox or a file to keep one off the phone. It is a normal calendar file, so any calendar can open it too.", look)
                    Button("Save a backup", main = true, icon = KueSettings.Icons.BACKUP) { saveTo.launch("KueDiary " + java.time.LocalDate.now() + ".ics") }
                    Button("Restore from a backup", icon = KueSettings.Icons.CALENDAR) { openFrom.launch(arrayOf("text/calendar", "application/ics", "text/x-vcalendar", "application/octet-stream", "*/*")) }
                    for (f in kept.take(5)) Button("Put back the copy from " + f.name.removePrefix("KueDiary ").removeSuffix(".ics")) {
                        Diary.told = Diary.restore(f.readText()).let { n -> "$n entries put back" }
                    }
                    KueSettings.Note("Syncing between your devices, and with iCloud and Outlook calendars, comes next.", look)
                }

                // 6. Privacy and storage
                KueSettings.Group(KueSettings.Icons.PRIVACY, "Privacy and storage", "Your diary stays on this phone", open == "privacy", look, { toggle("privacy") }) {
                    KueSettings.Note("There is no KueDiary server. Your diary stays on this phone, in KueDiary and its own phone calendar, and goes only where you save a backup. KueDiary only checks for a newer KueDiary.", look)
                    Button("Device permissions") { KueSettings.openPermissions(context) }
                }

                // 7. Your Kue apps
                KueSettings.Group(KueSettings.Icons.KUE, "Your Kue apps", KueSettings.appsLine(androidx.compose.ui.platform.LocalContext.current), open == "kue", look, { toggle("kue") }) {
                    KueSettings.KueApps(context.packageName, look)
                }

                // 8. Help and about
                KueSettings.Group(KueSettings.Icons.HELP, "Help and about", "Version " + BuildConfig.VERSION_NAME, open == "help", look, { toggle("help") }) {
                    KueSettings.Section("Version and updates", sectionOpen("help|Version and updates"), look, { flip("help|Version and updates") }) {
                        KueSettings.Fact("Version", BuildConfig.VERSION_NAME, look)
                        if (!BuildConfig.STORE) Button("Check for updates") {
                            scope.launch { Diary.told = Updates.updateByHand(context) { Updates.doing = it }; Updates.doing = "" }
                        }
                        if (!BuildConfig.STORE) {
                            KueSettings.Note("New versions are found each time KueDiary opens, downloaded out of sight and put on when you leave it. A notice says when it's on.", look)
                            if (!Updates.mayReopen(context)) Button("Open again by itself after updating") { Updates.openReopenPermission(context) }
                        }
                    }
                    KueSettings.Section("Report for Claude", sectionOpen("help|Report for Claude"), look, { flip("help|Report for Claude") }) {
                        Button("Copy report for Claude") {
                            val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                            clip?.setPrimaryClip(android.content.ClipData.newPlainText("KueDiary report", Report.text(context)))
                            Diary.told = "Report copied. Paste it into the chat."
                        }
                    }
                }
            }
        }
    }
}
