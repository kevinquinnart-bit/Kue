// v2026.12.27.4
package art.kquinn.kuehealth

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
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
import java.time.LocalDate
import kotlinx.coroutines.launch

/** Settings: the same eight groups in the same order as every Kue app. */
object SettingsPage {
    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val places =
        listOf(
            KueSettings.Place("account", "Account", null, "No account needed"),
            KueSettings.Place("app", "KueHealth", "Your watch", "Read my watch by itself"),
            KueSettings.Place("app", "KueHealth", "Goals", "Steps a day"),
            KueSettings.Place("app", "KueHealth", "Goals", "Sleep a night"),
            KueSettings.Place("app", "KueHealth", "Steps", "Watch and phone together"),
            KueSettings.Place("app", "KueHealth", "Units", "Miles or kilometres"),
            KueSettings.Place("app", "KueHealth", "Units", "Weight and height"),
            KueSettings.Place("app", "KueHealth", "Units", "Blood sugar"),
            KueSettings.Place("app", "KueHealth", "Women's health", "Show women's health"),
            KueSettings.Place("app", "KueHealth", "Health Connect", "Open Health Connect"),
            KueSettings.Place("app", "KueHealth", "Past readings", "Bring in past readings"),
            KueSettings.Place("look", "Look and feel", null, "Theme"),
            KueSettings.Place("look", "Look and feel", null, "Text size"),
            KueSettings.Place("look", "Look and feel", null, "Stronger contrast"),
            KueSettings.Place("notices", "Notifications", null, "Notices"),
            KueSettings.Place("notices", "Notifications", null, "Medicine reminders"),
            KueSettings.Place("notices", "Notifications", null, "Appointment reminders"),
            KueSettings.Place("notices", "Notifications", null, "Period reminder"),
            KueSettings.Place("backup", "Backup and sync", null, "Save a copy"),
            KueSettings.Place("backup", "Backup and sync", null, "Bring a copy back"),
            KueSettings.Place("backup", "Backup and sync", null, "Android's own backup"),
            KueSettings.Place("privacy", "Privacy and storage", null, "What leaves this phone"),
            KueSettings.Place("privacy", "Privacy and storage", null, "Device permissions"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueTV"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueSounds"),
            KueSettings.Place("kue", "Your Kue apps", null, "KueVault"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Version"),
            KueSettings.Place("help", "Help and about", "Version and updates", "Check for updates"),
            KueSettings.Place("help", "Help and about", "Problem report", "Copy problem report"),
        )

    @Composable
    fun Show(onPast: () -> Unit = {}, onWatch: () -> Unit = {}, onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        var open by rememberSaveable { mutableStateOf("app") }
        val toggle = { id: String -> open = if (open == id) "" else id }
        var sections by rememberSaveable { mutableStateOf("") }
        val sectionOpen = { id: String -> id in sections.split("\n") }
        // One section open at a time, as in every Kue app.
        val flip = { id: String -> sections = if (sectionOpen(id)) "" else "\n" + id }
        // A copy of what has been added, to a file the person picks, and back from one.
        var found by remember { mutableStateOf<Kept?>(null) }
        val saveCopy =
            rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
                if (uri != null)
                    Health.told =
                        if (
                            runCatching {
                                requireNotNull(context.contentResolver.openOutputStream(uri)).use {
                                    it.write(Mine.text().toByteArray())
                                }
                            }
                                .isSuccess
                        )
                            "Copy saved."
                        else "Couldn't save it there."
            }
        val openCopy =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    found =
                        runCatching {
                            requireNotNull(context.contentResolver.openInputStream(uri)).use {
                                String(it.readBytes())
                            }
                        }
                            .getOrNull()
                            ?.takeIf { "\"appointments\"" in it }
                            ?.let { Mine.read(it) }
                    if (found == null) Health.told = "That isn't a KueHealth copy."
                }
            }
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
                    KueSettings.Note(
                        "KueHealth needs no account. It reads Health Connect on this phone and has no server to send anything to.",
                        look,
                    )
                }

                // 2. KueHealth itself.
                KueSettings.Group(
                    KueSettings.Icons.APP,
                    "KueHealth",
                    Sums.count(Health.stepGoal) + " steps · " + Sums.hours(Health.sleepGoal) + " sleep",
                    open == "app",
                    look,
                    { toggle("app") },
                ) {
                    KueSettings.Section("Your watch", sectionOpen("app|Your watch"), look, { flip("app|Your watch") }) {
                        KueSettings.Note(
                            if (WatchKeep.on) "Read by itself, without its own app."
                            else "Can be read without its own app.",
                            look,
                        )
                        Button("Your watch", icon = HealthIcons.WATCH, onClick = onWatch)
                    }
                    KueSettings.Section("Goals", sectionOpen("app|Goals"), look, { flip("app|Goals") }) {
                        Words("Steps a day", 13, K.Soft)
                        FlowRow(
                            Modifier,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (n in listOf(5000L, 6000L, 8000L, 10000L, 12000L)) KueSettings.SubChip(
                                Sums.count(n),
                                Health.stepGoal == n,
                                look,
                            ) {
                                Health.chooseStepGoal(n)
                            }
                        }
                        Words("Sleep a night", 13, K.Soft)
                        FlowRow(
                            Modifier,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (n in listOf(390L, 420L, 450L, 480L, 510L)) KueSettings.SubChip(
                                Sums.hours(n),
                                Health.sleepGoal == n,
                                look,
                            ) {
                                Health.chooseSleepGoal(n)
                            }
                        }
                    }
                    KueSettings.Section("Steps", sectionOpen("app|Steps"), look, { flip("app|Steps") }) {
                        KueSettings.Toggle(
                            "Watch and phone together",
                            "Each fills in for the other when it isn't on you. The same steps are never counted twice.",
                            Health.together,
                            look,
                        ) {
                            Health.chooseTogether(it)
                            scope.launch { Health.refresh(context) }
                        }
                        if (Health.phone == "no")
                            KueSettings.Note(
                                "This phone can't count steps just now. Google Play services may need updating.",
                                look,
                            )
                    }
                    KueSettings.Section("Units", sectionOpen("app|Units"), look, { flip("app|Units") }) {
                        Words("Distance", 13, K.Soft)
                        Fields.Chips(listOf("Miles", "Kilometres"), if (Units.miles) "Miles" else "Kilometres") {
                            Units.chooseMiles(context, it == "Miles")
                        }
                        Words("Weight and height", 13, K.Soft)
                        val ways = mapOf("Stones, feet" to "st", "Pounds, feet" to "lb", "Kilograms, cm" to "kg")
                        Fields.Chips(ways.keys.toList(), ways.entries.first { it.value == Units.weight }.key) {
                            Units.chooseWeight(context, ways.getValue(it))
                        }
                        Words("Blood sugar", 13, K.Soft)
                        Fields.Chips(listOf("mmol/L", "mg/dL"), Units.sugarUnit) {
                            Units.chooseMg(context, it == "mg/dL")
                        }
                    }
                    KueSettings.Section(
                        "Women's health",
                        sectionOpen("app|Women's health"),
                        look,
                        { flip("app|Women's health") },
                    ) {
                        KueSettings.Toggle(
                            "Show women's health",
                            "Periods, pregnancy and menopause, under Readings. Turning it off hides it and its reminder; nothing is lost.",
                            Mine.women,
                            look,
                        ) {
                            Mine.chooseWomen(it)
                        }
                    }
                    KueSettings.Section(
                        "Health Connect",
                        sectionOpen("app|Health Connect"),
                        look,
                        { flip("app|Health Connect") },
                    ) {
                        KueSettings.Note(
                            "Health Connect is Android's own store for health readings. Your watch's app shares into it, or KueHealth does if it reads your watch itself.",
                            look,
                        )
                        Button("Open Health Connect", icon = KueSettings.Icons.OPEN) { Health.openSettings(context) }
                    }
                    KueSettings.Section(
                        "Past readings",
                        sectionOpen("app|Past readings"),
                        look,
                        { flip("app|Past readings") },
                    ) {
                        KueSettings.Note("Your history, from any watch or health app's files.", look)
                        Button(
                            if (Past.all.isEmpty()) "Bring in past readings" else "See past readings",
                            icon = HealthIcons.CHART,
                            onClick = onPast,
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
                    KueSettings.Toggle(
                        "Medicine reminders",
                        "At each time you set, with Taken and In 30 minutes.",
                        Mine.remindMedicines,
                        look,
                    ) {
                        Mine.chooseMedicines(it)
                    }
                    KueSettings.Toggle(
                        "Appointment reminders",
                        "The evening before, and 2 hours before.",
                        Mine.remindAppointments,
                        look,
                    ) {
                        Mine.chooseAppointments(it)
                    }
                    if (Mine.women)
                        KueSettings.Toggle(
                            "Period reminder",
                            "Two days before your next one is likely. The words are hidden on a locked phone that hides private notices.",
                            Mine.remindPeriods,
                            look,
                        ) {
                            Mine.choosePeriods(it)
                        }
                    if (!Nudges.exact(context))
                        Button("Remind me on the minute", icon = KueSettings.Icons.RING) {
                            Nudges.openExactSetting(context)
                        }
                    KueSettings.Toggle(
                        "Notices",
                        "All of KueHealth's notices, in your phone's settings.",
                        allowed,
                        look,
                    ) {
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
                        "Android's own backup keeps these settings, past readings and what you've added, and brings them back on a new phone. Your watch's readings stay in Health Connect.",
                        look,
                    )
                    Button("Save a copy", icon = KueSettings.Icons.BACKUP) {
                        saveCopy.launch("KueHealth " + LocalDate.now() + ".json")
                    }
                    KueSettings.Note(
                        "Appointments, medicines, results, your care, women's health and readings you typed in. Not past readings. Keep the file somewhere private.",
                        look,
                    )
                    if (found == null)
                        Button("Bring a copy back", icon = KueSettings.Icons.OPEN) {
                            openCopy.launch(arrayOf("application/json", "application/octet-stream", "text/plain"))
                        }
                    else {
                        Words("This replaces what's in KueHealth now.", 15)
                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            Button("Replace it", main = true) {
                                found?.let { k -> Mine.change { k } }
                                found = null
                                Health.told = "Brought back."
                            }
                            Button("Not now") { found = null }
                        }
                    }
                }

                // 6. Privacy and storage
                KueSettings.Group(
                    KueSettings.Icons.PRIVACY,
                    "Privacy and storage",
                    "Kept on this phone",
                    open == "privacy",
                    look,
                    { toggle("privacy") },
                ) {
                    KueSettings.Note(
                        "There is no KueHealth server. Your health stays on this phone, and in Android's own backup if you have that on. It only goes anywhere else if you share it. KueHealth goes online only to check for a newer KueHealth.",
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
                                    Health.told = Updates.updateByHand(context) { Updates.doing = it }
                                    Updates.doing = ""
                                }
                            }
                        if (!BuildConfig.STORE) {
                            KueSettings.Note(
                                "New versions are found each time KueHealth opens, downloaded out of sight and put on when you leave it. A notice says when it's on.",
                                look,
                            )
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
                            clip?.setPrimaryClip(ClipData.newPlainText("KueHealth report", Report.text()))
                            Health.told = "Report copied. Paste it where you want to send it."
                        }
                    }
                }
            }
        }
    }
}
