package art.kquinn.kuephone

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
    private val places = listOf(
        KueSettings.Place("account", "Account", null, "No account needed"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Make KuePhone your home screen"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Apps across"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Icon size"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Names under icons"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Background"),
        KueSettings.Place("app", "KuePhone", "Home screen", "Widgets"),
        KueSettings.Place("app", "KuePhone", "Gestures", "Swipe down"),
        KueSettings.Place("app", "KuePhone", "Gestures", "Keyboard with All apps"),
        KueSettings.Place("app", "KuePhone", "All apps", "New apps on the home screen"),
        KueSettings.Place("app", "KuePhone", "All apps", "Hidden apps"),
        KueSettings.Place("app", "KuePhone", "Notification dots", "Notification dots"),
        KueSettings.Place("look", "Look and feel", null, "Text size"),
        KueSettings.Place("look", "Look and feel", null, "Stronger contrast"),
        KueSettings.Place("notices", "Notifications", null, "Update notice"),
        KueSettings.Place("notices", "Notifications", null, "Notification dots"),
        KueSettings.Place("backup", "Backup and sync", null, "Android's own backup"),
        KueSettings.Place("privacy", "Privacy and storage", null, "What leaves this phone"),
        KueSettings.Place("privacy", "Privacy and storage", null, "Device permissions"),
        KueSettings.Place("kue", "Your Kue apps", null, "KueTV"),
        KueSettings.Place("kue", "Your Kue apps", null, "KueSounds"),
        KueSettings.Place("kue", "Your Kue apps", null, "KueVault"),
        KueSettings.Place("kue", "Your Kue apps", null, "KuePhotos"),
        KueSettings.Place("help", "Help and about", "Version and updates", "Version"),
        KueSettings.Place("help", "Help and about", "Version and updates", "Check for updates"),
        KueSettings.Place("help", "Help and about", "Report for Claude", "Copy report for Claude"),
    )

    @Composable
    fun Show(onBack: () -> Unit, onChooseHome: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        var open by rememberSaveable { mutableStateOf("app") }
        val toggle = { id: String -> open = if (open == id) "" else id }
        var sections by rememberSaveable { mutableStateOf("\napp|Home screen") }
        val sectionOpen = { id: String -> id in sections.split("\n") }
        // One section open at a time, as in every Kue app.
        val flip = { id: String -> sections = if (sectionOpen(id)) "" else "\n" + id }
        var query by rememberSaveable { mutableStateOf("") }
        var searching by rememberSaveable { mutableStateOf(false) }
        var dotsAllowed by rememberSaveable { mutableStateOf(Dots.allowed(context)) }
        // Coming back from the phone's own settings page: read again what was allowed there.
        LaunchedEffect(Nav.isHome) { dotsAllowed = Dots.allowed(context) }
        BackHandler(enabled = searching) { searching = false; query = "" }
        BackHandler(enabled = !searching && Nav.sheet == null, onBack = onBack)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Title("Settings", onBack) { KueSettings.SearchButton(searching, look) { searching = !searching; if (!searching) query = "" } }
            Column(Modifier.padding(horizontal = 16.dp).padding(top = 10.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (searching) KueSettings.Search(query, places, look, { query = it }, focus = true) { p ->
                    query = ""
                    searching = false
                    open = p.group
                    if (p.section != null && !sectionOpen(p.group + "|" + p.section)) flip(p.group + "|" + p.section)
                }

                // 1. Account
                KueSettings.Group(KueSettings.Icons.ACCOUNT, "Account", "No account needed", open == "account", look, { toggle("account") }) {
                    KueSettings.Note("KuePhone needs no sign-in. Your home screen stays on this phone.", look)
                }

                // 2. KuePhone itself
                val summary = (if (Nav.isHome) "Your home screen" else "Not your home screen yet") + " · " + Phone.columns + " across"
                KueSettings.Group(KueSettings.Icons.APP, "KuePhone", summary, open == "app", look, { toggle("app") }) {
                    KueSettings.Section("Home screen", sectionOpen("app|Home screen"), look, { flip("app|Home screen") }, note = if (Nav.isHome) "" else "Not chosen yet") {
                        if (Nav.isHome) KueSettings.Fact("Home screen", "KuePhone", look)
                        else Button("Make KuePhone your home screen", main = true, modifier = Modifier.fillMaxWidth(), onClick = onChooseHome)
                        KueSettings.Choices("Apps across", listOf("4", "5", "6"), Phone.columns - 4, look) { Phone.chooseColumns(it + 4) }
                        KueSettings.Scale("Icon size", 5, Phone.iconStep, look) { Phone.chooseIconStep(it) }
                        KueSettings.Toggle("Names under icons", "Off: icons only, for a cleaner look.", Phone.labels, look) { Phone.chooseLabels(it) }
                        KueSettings.Choices("Background", listOf("Wallpaper", "Darker", "Kue dark"), Phone.background, look) { Phone.chooseBackground(it) }
                        Button("Add a widget", modifier = Modifier.fillMaxWidth(), icon = PhoneIcons.WIDGET) { Nav.sheet = Sheet.WidgetPicker }
                        KueSettings.Note("Or hold an empty spot on the home screen.", look)
                    }
                    KueSettings.Section("Gestures", sectionOpen("app|Gestures"), look, { flip("app|Gestures") }) {
                        KueSettings.Choices("Swipe down", listOf("Notifications", "Search apps"), Phone.swipeDown, look) { Phone.chooseSwipeDown(it) }
                        KueSettings.Note("Swipe up anywhere on the home screen for All apps.", look)
                        KueSettings.Toggle("Keyboard with All apps", "The keyboard comes up as soon as All apps opens.", Phone.keyboardFirst, look) { Phone.chooseKeyboardFirst(it) }
                    }
                    val hidden = Phone.hidden.mapNotNull { Apps.byKey[it] }
                    KueSettings.Section("All apps", sectionOpen("app|All apps"), look, { flip("app|All apps") }, note = if (hidden.isEmpty()) "" else hidden.size.toString() + " hidden") {
                        KueSettings.Toggle("New apps on the home screen", "A new app goes on the home screen as well as All apps.", Phone.newAppsHome, look) { Phone.chooseNewAppsHome(it) }
                        if (hidden.isEmpty()) KueSettings.Note("No hidden apps. Hold an app in All apps and tap Hide.", look)
                        for (a in hidden) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                AppIcon(a.key, 36.dp)
                                Spacer(Modifier.width(12.dp))
                                Words(a.label, 15, modifier = Modifier.weight(1f))
                                Button("Show") { Phone.hide(a.key, false) }
                            }
                        }
                    }
                    KueSettings.Section("Notification dots", sectionOpen("app|Notification dots"), look, { flip("app|Notification dots") }, note = if (Phone.dots && !dotsAllowed) "Not allowed yet" else "") {
                        DotsSetting(dotsAllowed)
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
                KueSettings.Group(KueSettings.Icons.NOTICES, "Notifications", "Update notice: " + (if (allowed) "on" else "off") + " · dots: " + (if (Phone.dots && dotsAllowed) "on" else "off"), open == "notices", look, { toggle("notices") }) {
                    KueSettings.Toggle("Update notice", "Says when a new KuePhone is on.", allowed, look) {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, context.packageName)
                                    .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK),
                            )
                        }
                    }
                    DotsSetting(dotsAllowed)
                }

                // 5. Backup and sync
                KueSettings.Group(KueSettings.Icons.BACKUP, "Backup and sync", "Kept by Android's own backup", open == "backup", look, { toggle("backup") }) {
                    KueSettings.Note("Android's own backup keeps your home screen layout and these settings, and brings them back on a new phone. Widgets are added again there: Android doesn't carry them over.", look)
                }

                // 6. Privacy and storage
                KueSettings.Group(KueSettings.Icons.PRIVACY, "Privacy and storage", "Nothing leaves this phone", open == "privacy", look, { toggle("privacy") }) {
                    KueSettings.Note("There is no KuePhone server, no ads and no tracking. KuePhone only asks GitHub whether a newer KuePhone is out. Notification dots count notifications on this phone and keep nothing.", look)
                    Button("Device permissions", modifier = Modifier.fillMaxWidth()) { KueSettings.openPermissions(context) }
                }

                // 7. Your Kue apps
                KueSettings.Group(KueSettings.Icons.KUE, "Your Kue apps", "KueTV, KueSounds, KueVault, KuePhotos", open == "kue", look, { toggle("kue") }) {
                    KueSettings.KueApps(context.packageName, look)
                }

                // 8. Help and about
                KueSettings.Group(KueSettings.Icons.HELP, "Help and about", "Version " + BuildConfig.VERSION_NAME, open == "help", look, { toggle("help") }) {
                    KueSettings.Section("Version and updates", sectionOpen("help|Version and updates"), look, { flip("help|Version and updates") }) {
                        KueSettings.Fact("Version", BuildConfig.VERSION_NAME, look)
                        if (!BuildConfig.STORE) Button("Check for updates", modifier = Modifier.fillMaxWidth()) {
                            scope.launch { Ui.say(Updates.updateByHand(context) { Updates.doing = it }); Updates.doing = "" }
                        }
                    }
                    KueSettings.Section("Report for Claude", sectionOpen("help|Report for Claude"), look, { flip("help|Report for Claude") }) {
                        Button("Copy report for Claude", modifier = Modifier.fillMaxWidth()) {
                            val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                            clip?.setPrimaryClip(android.content.ClipData.newPlainText("KuePhone report", Report.text(context)))
                            Ui.say("Report copied. Paste it into the chat.")
                        }
                    }
                }
            }
        }
    }

    /** Notification dots: on or off, and the phone's own yes they need. */
    @Composable
    private fun DotsSetting(allowed: Boolean) {
        val context = LocalContext.current
        KueSettings.Toggle("Notification dots", "A count on the icon of each app with notifications.", Phone.dots, K.look) { Phone.chooseDots(it) }
        if (Phone.dots && !allowed) {
            Button("Allow notification access for the dots", main = true, modifier = Modifier.fillMaxWidth()) { Dots.ask(context) }
            KueSettings.Note("On the page that opens, switch KuePhone on. KuePhone only counts them.", K.look)
        }
    }
}
