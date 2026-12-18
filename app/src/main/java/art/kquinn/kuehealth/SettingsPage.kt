package art.kquinn.kuehealth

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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

// v0.2 (18 December 2026): the switch for steps from the watch and the phone together.
// v0.1 (13 December 2026): the first KueHealth.

/** Settings: the same eight groups in the same order as every Kue app. */
object SettingsPage {
    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val places = listOf(
        KueSettings.Place("account", "Account", null, "No account needed"),
        KueSettings.Place("app", "KueHealth", "Goals", "Steps a day"),
        KueSettings.Place("app", "KueHealth", "Goals", "Sleep a night"),
        KueSettings.Place("app", "KueHealth", "Steps", "Watch and phone together"),
        KueSettings.Place("app", "KueHealth", "Health Connect", "Open Health Connect"),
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
        var sections by rememberSaveable { mutableStateOf("\napp|Steps") }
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
                    KueSettings.Note("KueHealth needs no account. It reads Health Connect on this phone and sends nothing anywhere.", look)
                }

                // 2. KueHealth itself.
                KueSettings.Group(KueSettings.Icons.APP, "KueHealth", Sums.count(Health.stepGoal) + " steps · " + Sums.hours(Health.sleepGoal) + " sleep", open == "app", look, { toggle("app") }) {
                    KueSettings.Section("Goals", sectionOpen("app|Goals"), look, { flip("app|Goals") }) {
                        Words("Steps a day", 14, K.Soft)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (n in listOf(5000L, 6000L, 8000L, 10000L, 12000L)) KueSettings.SubChip(Sums.count(n), Health.stepGoal == n, look) { Health.chooseStepGoal(n) }
                        }
                        Words("Sleep a night", 14, K.Soft)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (n in listOf(390L, 420L, 450L, 480L, 510L)) KueSettings.SubChip(Sums.hours(n), Health.sleepGoal == n, look) { Health.chooseSleepGoal(n) }
                        }
                    }
                    KueSettings.Section("Steps", sectionOpen("app|Steps"), look, { flip("app|Steps") }) {
                        KueSettings.Toggle("Watch and phone together", "Each fills in for the other when it isn't on you. The same steps are never counted twice.", Health.together, look) {
                            Health.chooseTogether(it)
                            scope.launch { Health.refresh(context) }
                        }
                        if (Health.phone == "no") KueSettings.Note("This phone can't count steps just now. Google Play services may need updating.", look)
                    }
                    KueSettings.Section("Health Connect", sectionOpen("app|Health Connect"), look, { flip("app|Health Connect") }) {
                        KueSettings.Note("Health Connect is Android's own store for health readings. Your watch's app shares into it; KueHealth only reads.", look)
                        Button("Open Health Connect", icon = KueSettings.Icons.OPEN) { Health.openSettings(context) }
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
                    KueSettings.Toggle("Notices", "When a new KueHealth is on.", allowed, look) {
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
                KueSettings.Group(KueSettings.Icons.BACKUP, "Backup and sync", "Kept by Android's own backup", open == "backup", look, { toggle("backup") }) {
                    KueSettings.Note("Android's own backup keeps these settings and brings them back on a new phone. Your health readings stay in Health Connect.", look)
                }

                // 6. Privacy and storage
                KueSettings.Group(KueSettings.Icons.PRIVACY, "Privacy and storage", "Nothing leaves this phone", open == "privacy", look, { toggle("privacy") }) {
                    KueSettings.Note("There is no KueHealth server. Your health readings never leave this phone. KueHealth only checks for a newer KueHealth.", look)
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
                            scope.launch { Health.told = Updates.updateByHand(context) { Updates.doing = it }; Updates.doing = "" }
                        }
                        if (!BuildConfig.STORE) {
                            KueSettings.Note("New versions are found each time KueHealth opens, downloaded out of sight and put on when you leave it. A notice says when it's on.", look)
                            if (!Updates.mayReopen(context)) Button("Open again by itself after updating") { Updates.openReopenPermission(context) }
                        }
                    }
                    KueSettings.Section("Report for Claude", sectionOpen("help|Report for Claude"), look, { flip("help|Report for Claude") }) {
                        Button("Copy report for Claude") {
                            val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                            clip?.setPrimaryClip(android.content.ClipData.newPlainText("KueHealth report", Report.text(context)))
                            Health.told = "Report copied. Paste it into the chat."
                        }
                    }
                }
            }
        }
    }
}
