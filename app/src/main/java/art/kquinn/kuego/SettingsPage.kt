// v2026.12.29
package art.kquinn.kuego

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
            KueSettings.Place("account", "Account", null, "TfL key"),
            KueSettings.Place("app", "KueGo", "Live times", "Keep live times up to date"),
            KueSettings.Place("app", "KueGo", "Journeys", "Start from where you are"),
            KueSettings.Place("app", "KueGo", "Journeys", "Quickest, fewest changes or least walking"),
            KueSettings.Place("app", "KueGo", "Journeys", "Step-free"),
            KueSettings.Place("app", "KueGo", "Map", "Map look"),
            KueSettings.Place("app", "KueGo", "Map", "Buildings in 3D"),
            KueSettings.Place("app", "KueGo", "Map", "Keep London's map for no signal"),
            KueSettings.Place("app", "KueGo", "Home and saved places", "Home"),
            KueSettings.Place("app", "KueGo", "Home and saved places", "Clear recent places"),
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
            KueSettings.Place("help", "Help and about", "Where the maps and times come from", "TfL, OpenStreetMap"),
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

                // 1. Account: the one outside key, kept apart from the everyday settings.
                KueSettings.Group(
                    KueSettings.Icons.ACCOUNT,
                    "Account",
                    if (Go.tflKey.isNotBlank()) "TfL key added" else "No account needed",
                    open == "account",
                    look,
                    { toggle("account") },
                ) {
                    KueSettings.Section(
                        "TfL key",
                        sectionOpen("account|TfL key"),
                        look,
                        { flip("account|TfL key") },
                        note = if (Go.tflKey.isNotBlank()) "added" else "",
                    ) {
                        KueSettings.Note(
                            "KueGo works without one. A free TfL key lets it ask TfL more often, for live times every few seconds.",
                            look,
                        )
                        var key by remember { mutableStateOf(Go.tflKey) }
                        Field(key, "Paste your TfL key", Modifier.fillMaxWidth()) { key = it.trim() }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button("Save key", main = true) {
                                Go.chooseTflKey(key)
                                Go.told = if (key.isBlank()) "TfL key taken off." else "TfL key saved."
                            }
                            Button("Get a free key", icon = KueSettings.Icons.OPEN) {
                                Rides.view(context, Uri.parse("https://api-portal.tfl.gov.uk/"))
                            }
                        }
                    }
                }

                // 2. KueGo itself. Every automatic rule is one switch for the whole app, on to start.
                KueSettings.Group(
                    KueSettings.Icons.APP,
                    "KueGo",
                    Go.home?.let { "Home: " + it.name } ?: "No home set",
                    open == "app",
                    look,
                    { toggle("app") },
                ) {
                    KueSettings.Section("Live times", sectionOpen("app|Live times"), look, { flip("app|Live times") }) {
                        KueSettings.Toggle(
                            "Keep live times up to date",
                            "Near me asks TfL again every 45 seconds while it is open.",
                            Go.fresh,
                            look,
                        ) {
                            Go.chooseFresh(it)
                        }
                    }
                    KueSettings.Section("Journeys", sectionOpen("app|Journeys"), look, { flip("app|Journeys") }) {
                        KueSettings.Toggle(
                            "Start from where you are",
                            "A new journey starts from your phone's location.",
                            Go.startHere,
                            look,
                        ) {
                            Go.chooseStartHere(it)
                        }
                        KueSettings.Choices(
                            "Public transport",
                            listOf("Quickest", "Fewest changes", "Least walking"),
                            Go.prefer,
                            look,
                        ) {
                            Go.choosePrefer(it)
                        }
                        KueSettings.Toggle(
                            "Step-free",
                            "Only journeys with no steps between street and train or bus.",
                            Go.stepFree,
                            look,
                        ) {
                            Go.chooseStepFree(it)
                        }
                    }
                    KueSettings.Section(
                        "Map",
                        sectionOpen("app|Map"),
                        look,
                        { flip("app|Map") },
                        note = GoMap.styles[Go.mapShown],
                    ) {
                        KueSettings.Choices("Map look", GoMap.styles, Go.mapShown, look) { Go.chooseMapLook(it) }
                        KueSettings.Toggle(
                            "Buildings in 3D",
                            "Close in, the map leans back and the buildings stand up. Two fingers up or down the map tilt it by hand.",
                            Go.solid,
                            look,
                        ) {
                            Go.chooseSolid(it)
                        }
                        KueSettings.Toggle(
                            "Keep London's map for no signal",
                            "London's map and the Tube and rail lines saved on the phone, on Wi-Fi only. Buses you look at are kept too.",
                            Go.offline,
                            look,
                        ) { on ->
                            Go.chooseOffline(on)
                            if (on) Offline.keepUp(context)
                            else Offline.remove(context) { Go.told = "London's map taken off this phone." }
                        }
                        LaunchedEffect(Unit) { if (Go.offline) Offline.keepUp(context) }
                        OfflineLine()
                    }
                    KueSettings.Section(
                        "Home and saved places",
                        sectionOpen("app|Home and saved places"),
                        look,
                        { flip("app|Home and saved places") },
                        note = Go.saved.size.toString() + " saved",
                    ) {
                        KueSettings.Fact("Home", Go.home?.name ?: "Not set", look)
                        KueSettings.Note(
                            "Set home with the house sign beside any place when you search. Keep a place with the star.",
                            look,
                        )
                        if (Go.home != null)
                            Button("Clear home", icon = KueSettings.Icons.BIN) {
                                Go.chooseHome(null)
                                Go.told = "Home cleared."
                            }
                        if (Go.recent.isNotEmpty())
                            Button("Clear recent places", icon = KueSettings.Icons.BIN) {
                                Go.forgetRecent()
                                Go.told = "Recent places cleared."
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
                    KueSettings.Toggle("Notices", "When a new KueGo is on.", allowed, look) {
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
                        "Android's own backup keeps these settings, your home and saved places, and brings them back on a new phone. Your TfL key isn't backed up.",
                        look,
                    )
                }

                // 6. Privacy and storage
                KueSettings.Group(
                    KueSettings.Icons.PRIVACY,
                    "Privacy and storage",
                    "No KueGo server",
                    open == "privacy",
                    look,
                    { toggle("privacy") },
                ) {
                    KueSettings.Note(
                        "There is no KueGo server and no account. To find your journey, the places you choose and where you are go to TfL, and to OpenStreetMap's search and route finders. Cab and coach apps only see what you paste into them.",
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
                                    Go.told = Updates.updateByHand(context) { Updates.doing = it }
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
                        "Where the maps and times come from",
                        sectionOpen("help|Where the maps and times come from"),
                        look,
                        { flip("help|Where the maps and times come from") },
                    ) {
                        KueSettings.Note(
                            "Live times, journeys and line status: Powered by TfL Open Data. Contains OS data © Crown copyright and database rights 2016, and Geomni UK Map data © and database rights 2019.",
                            look,
                        )
                        KueSettings.Note(
                            "Maps, place search and routes for walking, driving and cycling: © OpenStreetMap contributors. Maps drawn by OpenFreeMap and MapLibre; search by Photon; routes by FOSSGIS.",
                            look,
                        )
                    }
                    KueSettings.Section(
                        "Problem report",
                        sectionOpen("help|Problem report"),
                        look,
                        { flip("help|Problem report") },
                    ) {
                        Button("Copy problem report") {
                            val clip = context.getSystemService(ClipboardManager::class.java)
                            clip?.setPrimaryClip(ClipData.newPlainText("KueGo report", Report.text(context)))
                            Go.told = "Report copied. Paste it where you want to send it."
                        }
                    }
                }
            }
        }
    }
}
