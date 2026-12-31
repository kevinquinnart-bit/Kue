// v2026.12.31
package art.kquinn.kuehome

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Settings: the same eight groups in the same order as every Kue app. */
object SettingsPage {
    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val places =
        listOf(
            KueSettings.Place("account", "Account", null, "No account needed"),
            KueSettings.Place("app", "KueHome", "Lights", "Add new lights by itself"),
            KueSettings.Place("app", "KueHome", "Lights", "Connect when KueHome opens"),
            KueSettings.Place("app", "KueHome", "Lights", "Let go of the lights when you leave"),
            KueSettings.Place("app", "KueHome", "Timers", "Exact times"),
            KueSettings.Place("look", "Look and feel", null, "Theme"),
            KueSettings.Place("look", "Look and feel", null, "Text size"),
            KueSettings.Place("look", "Look and feel", null, "Stronger contrast"),
            KueSettings.Place("notices", "Notifications", null, "Update notice"),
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
                        "KueHome talks to your lights and plugs directly, over Bluetooth or your own Wi-Fi: WiZ, LIFX, Philips Hue, Yeelight, WLED, Shelly, Tasmota, TP-Link Kasa and Govee. No account, no sign-in, nothing to pay. Yeelight and Govee need LAN control turned on once in their own app.",
                        look,
                    )
                }

                // 2. KueHome itself. Every automatic rule is one switch for the whole app, on to start.
                val count = Lights.list.size
                KueSettings.Group(
                    KueSettings.Icons.APP,
                    "KueHome",
                    if (count == 1) "1 light" else "$count lights",
                    open == "app",
                    look,
                    { toggle("app") },
                ) {
                    KueSettings.Section("Lights", sectionOpen("app|Lights"), look, { flip("app|Lights") }) {
                        KueSettings.Toggle(
                            "Add new lights by itself",
                            "Lights found nearby are added straight away.",
                            Lights.addByItself,
                            look,
                        ) {
                            Lights.chooseAddByItself(it)
                        }
                        KueSettings.Toggle(
                            "Connect when KueHome opens",
                            "So the first tap answers at once.",
                            Lights.connectOnOpen,
                            look,
                        ) {
                            Lights.chooseConnectOnOpen(it)
                        }
                        KueSettings.Toggle(
                            "Let go of the lights when you leave",
                            "So the remote, another phone or another app can reach them.",
                            Lights.letGoOnLeave,
                            look,
                        ) {
                            Lights.chooseLetGoOnLeave(it)
                        }
                    }
                    val exact = Times.exact(context)
                    KueSettings.Section(
                        "Timers",
                        sectionOpen("app|Timers"),
                        look,
                        { flip("app|Timers") },
                        note = if (exact) "" else "Can run late",
                    ) {
                        KueSettings.Fact("Exact times", if (exact) "Allowed" else "Not allowed", look)
                        if (!exact)
                            Button("Make times exact", main = true, modifier = Modifier.fillMaxWidth()) {
                                Times.openExactSetting(context)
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
                    "Update notice: " + if (allowed) "on" else "off",
                    open == "notices",
                    look,
                    { toggle("notices") },
                ) {
                    KueSettings.Toggle("Update notice", "Says when a new KueHome is on.", allowed, look) {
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
                        "Android's own backup keeps your lights, their names and times, and these settings, and brings them back on a new phone.",
                        look,
                    )
                }

                // 6. Privacy and storage
                KueSettings.Group(
                    KueSettings.Icons.PRIVACY,
                    "Privacy and storage",
                    "Nothing leaves this phone",
                    open == "privacy",
                    look,
                    { toggle("privacy") },
                ) {
                    KueSettings.Note(
                        "There is no KueHome server. Nothing goes on the internet except checking for a newer KueHome. The phone talks to your lights over Bluetooth, and Bluetooth is never used to work out where you are.",
                        look,
                    )
                    Button("Device permissions", modifier = Modifier.fillMaxWidth()) {
                        KueSettings.openPermissions(context)
                    }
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
                            Button("Check for updates", modifier = Modifier.fillMaxWidth()) {
                                scope.launch {
                                    Lights.told = Updates.updateByHand(context) { Updates.doing = it }
                                    Updates.doing = ""
                                }
                            }
                        if (!BuildConfig.STORE) {
                            UpdateSwitch(look)
                            if (!Updates.mayReopen(context))
                                Button("Open again by itself after updating", modifier = Modifier.fillMaxWidth()) {
                                    Updates.openReopenPermission(context)
                                }
                        }
                    }
                    KueSettings.Section(
                        "Problem report",
                        sectionOpen("help|Problem report"),
                        look,
                        { flip("help|Problem report") },
                    ) {
                        Button("Copy problem report", modifier = Modifier.fillMaxWidth()) {
                            val clip = context.getSystemService(ClipboardManager::class.java)
                            clip?.setPrimaryClip(ClipData.newPlainText("KueHome report", Report.text(context)))
                            Lights.told = "Report copied. Paste it where you want to send it."
                        }
                    }
                }
            }
        }
    }
}
