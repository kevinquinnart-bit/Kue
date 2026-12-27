// v2026.12.27.4
package art.kquinn.kuecar

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Settings: the same eight groups in the same order as every Kue app. */
object SettingsPage {
    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val places =
        listOf(
            KueSettings.Place("account", "Account", "DVSA keys", "DVSA keys"),
            KueSettings.Place("account", "Account", "Fuel Finder keys", "Fuel Finder keys"),
            KueSettings.Place("app", "KueCar", "Reminders", "Remind me before things are due"),
            KueSettings.Place("app", "KueCar", "DVSA", "Ask DVSA again about every car"),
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
            KueSettings.Place("help", "Help and about", "Problem report", "Copy problem report"),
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

                // 1. Account: DVSA's free keys for the MOT history, and Fuel Finder's for live prices.
                KueSettings.Group(
                    KueSettings.Icons.ACCOUNT,
                    "Account",
                    when {
                        Garage.hasKeys() && Fuel.keyed -> "DVSA and Fuel Finder keys added"
                        Garage.hasKeys() -> "DVSA keys added"
                        Fuel.keyed -> "Fuel Finder keys added"
                        else -> "No keys added"
                    },
                    open == "account",
                    look,
                    { toggle("account") },
                ) {
                    KueSettings.Section(
                        "DVSA keys",
                        sectionOpen("account|DVSA keys"),
                        look,
                        { flip("account|DVSA keys") },
                    ) {
                        DvsaKeys(look)
                    }
                    KueSettings.Section(
                        "Fuel Finder keys",
                        sectionOpen("account|Fuel Finder keys"),
                        look,
                        { flip("account|Fuel Finder keys") },
                    ) {
                        FuelKeys(look)
                    }
                }

                // 2. KueCar itself. Every automatic rule is one switch for the whole app, on to start.
                val count = Garage.cars.size
                KueSettings.Group(
                    KueSettings.Icons.APP,
                    "KueCar",
                    if (count == 1) "1 car" else "$count cars",
                    open == "app",
                    look,
                    { toggle("app") },
                ) {
                    KueSettings.Section("Reminders", sectionOpen("app|Reminders"), look, { flip("app|Reminders") }) {
                        KueSettings.Toggle(
                            "Remind me before things are due",
                            "MOT, tax, insurance and service: a month before, two weeks before, the day before and on the day.",
                            Garage.remind,
                            look,
                        ) {
                            Garage.chooseRemind(it)
                            Reminders.schedule(context)
                        }
                    }
                    if (Garage.hasKeys())
                        KueSettings.Section("DVSA", sectionOpen("app|DVSA"), look, { flip("app|DVSA") }) {
                            KueSettings.Note("KueCar asks DVSA about each car once a day, when it opens.", look)
                            Button("Ask DVSA again about every car", icon = CarIcons.REFRESH) {
                                scope.launch {
                                    Garage.told = "Asking DVSA"
                                    Garage.refreshAll(force = true)
                                    Garage.told = "Up to date with DVSA."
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
                    KueSettings.Toggle("Notices", "Reminders, and when a new KueCar is on.", allowed, look) {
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
                        "Android's own backup keeps your cars, their dates, services and fill-ups, and these settings, and brings them back on a new phone. Keys stay on this phone only.",
                        look,
                    )
                }

                // 6. Privacy and storage
                KueSettings.Group(
                    KueSettings.Icons.PRIVACY,
                    "Privacy and storage",
                    "No KueCar server",
                    open == "privacy",
                    look,
                    { toggle("privacy") },
                ) {
                    KueSettings.Note(
                        "There is no KueCar server. A number plate goes to DVSA, and a postcode you type goes to postcodes.io. The UK's fuel prices all come down here, so KueCar never sends where you are.",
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
                                    Garage.told = Updates.updateByHand(context) { Updates.doing = it }
                                    Updates.doing = ""
                                }
                            }
                        if (!BuildConfig.STORE) {
                            KueSettings.Note(
                                "New versions are found each time KueCar opens, downloaded out of sight and put on when you leave it. A notice says when it's on.",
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
                            clip?.setPrimaryClip(ClipData.newPlainText("KueCar report", Report.text()))
                            Garage.told = "Report copied. Paste it where you want to send it."
                        }
                    }
                }
            }
        }
    }

    /** DVSA's three keys, typed or pasted in. Kept in the phone's own locked store, never backed up. */
    @Composable
    private fun DvsaKeys(look: KueSettings.Look) {
        val context = LocalContext.current
        var id by rememberSaveable { mutableStateOf("") }
        var secret by rememberSaveable { mutableStateOf("") }
        var key by rememberSaveable { mutableStateOf("") }
        if (Garage.hasKeys()) {
            KueSettings.Note("DVSA's keys are in. KueCar looks cars up and fills in every MOT.", look)
            Button("Remove the keys", icon = KueSettings.Icons.BIN) {
                Garage.forgetKeys()
                Garage.told = "DVSA keys removed."
            }
            return
        }
        KueSettings.Note(
            "DVSA gives free keys for the MOT history. Ask for them at documentation.history.mot.api.gov.uk/mot-history-api/register and paste the three in here.",
            look,
        )
        Button("Ask DVSA for keys", icon = KueSettings.Icons.OPEN) {
            runCatching {
                context.startActivity(
                    Intent(
                            Intent.ACTION_VIEW,
                            Uri.parse("https://documentation.history.mot.api.gov.uk/mot-history-api/register"),
                        )
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        Bits.Field("Client ID", id) { id = it.trim() }
        Bits.Field("Client secret", secret) { secret = it.trim() }
        Bits.Field("API key", key) { key = it.trim() }
        if (id.isNotEmpty() && secret.isNotEmpty() && key.isNotEmpty())
            Button("Save the keys", main = true) {
                Garage.keepKeys(id, secret, key)
                id = ""
                secret = ""
                key = ""
                Garage.told = "DVSA keys saved."
            }
    }

    /** Fuel Finder's two keys, for live prices. Without them, prices come from its twice-a-day file. */
    @Composable
    private fun FuelKeys(look: KueSettings.Look) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var id by rememberSaveable { mutableStateOf("") }
        var secret by rememberSaveable { mutableStateOf("") }
        if (Fuel.keyed) {
            KueSettings.Note(Fuel.problem.ifEmpty { "Fuel prices are live." }, look)
            Button("Remove the keys", icon = KueSettings.Icons.BIN) {
                Fuel.forgetKeys()
                Garage.told = "Fuel Finder keys removed."
            }
            return
        }
        KueSettings.Note("Without keys, prices are updated twice a day. With the government's free keys, live.", look)
        Button("Get the keys", icon = KueSettings.Icons.OPEN) { Ways.web(context, Fuel.ABOUT) }
        Bits.Field("Client ID", id) { id = it.trim() }
        Bits.Field("Client secret", secret) { secret = it.trim() }
        if (id.isNotEmpty() && secret.isNotEmpty())
            Button("Save the keys", main = true) {
                Fuel.keepKeys(id, secret)
                id = ""
                secret = ""
                Garage.told = "Trying the keys"
                scope.launch {
                    Fuel.refresh(byHand = true)
                    Garage.told = Fuel.problem.ifEmpty { "Fuel prices are live." }
                }
            }
    }
}
