// v2026.12.31
package art.kquinn.kuephotos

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
            KueSettings.Place("account", "Account", null, "Archive place"),
            KueSettings.Place("account", "Account", null, "Only on Wi-Fi"),
            KueSettings.Place("app", "KuePhotos", "Photos page", "Photo size"),
            KueSettings.Place("app", "KuePhotos", "Photos page", "Headings by day or month"),
            KueSettings.Place("app", "KuePhotos", "Photos page", "Videos among the photos"),
            KueSettings.Place("look", "Look and feel", null, "Theme"),
            KueSettings.Place("look", "Look and feel", null, "Text size"),
            KueSettings.Place("look", "Look and feel", null, "Stronger contrast"),
            KueSettings.Place("notices", "Notifications", null, "Update notice"),
            KueSettings.Place("backup", "Backup and sync", null, "Android's own backup"),
            KueSettings.Place("privacy", "Privacy and storage", null, "Look inside my photos"),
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
    fun Show(onBack: () -> Unit, onChoosePlace: () -> Unit) {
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

                // 1. Account: where the archive goes (a Google account or the home computer).
                val place = Archive.place
                KueSettings.Group(
                    KueSettings.Icons.ACCOUNT,
                    "Account",
                    place?.let { "Archive: " + it.label } ?: "No archive place yet",
                    open == "account",
                    look,
                    { toggle("account") },
                ) {
                    if (place == null)
                        KueSettings.Note(
                            "Choose where your archive goes: a Google account, your home computer, or another cloud storage.",
                            look,
                        )
                    else KueSettings.Fact("Archive place", place.label, look)
                    Button(
                        if (place == null) "Choose where the archive goes" else "Change where the archive goes",
                        main = place == null,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onChoosePlace,
                    )
                    if (place?.kind == PlaceKind.GOOGLE) {
                        KueSettings.Toggle(
                            "Only on Wi-Fi",
                            "Archiving to Google waits for Wi-Fi, so it doesn't use your phone's data.",
                            Archive.wifiOnly,
                            look,
                        ) {
                            Archive.chooseWifiOnly(it)
                        }
                        Button(
                            "Sign in to " + place.email + " again",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onChoosePlace,
                        )
                    }
                    if (place?.kind == PlaceKind.HOME)
                        Button(
                            "Type the computer's password again",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onChoosePlace,
                        )
                    if (place?.kind == PlaceKind.DAV)
                        Button(
                            "Type the " + (place.service ?: "storage") + " password again",
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onChoosePlace,
                        )
                }

                // 2. KuePhotos itself
                val app =
                    "Photo size " + (Prefs.columns) + " across" + if (Prefs.byMonth) " · by month" else " · by day"
                KueSettings.Group(KueSettings.Icons.APP, "KuePhotos", app, open == "app", look, { toggle("app") }) {
                    KueSettings.Section(
                        "Photos page",
                        sectionOpen("app|Photos page"),
                        look,
                        { flip("app|Photos page") },
                    ) {
                        // Fewer across is bigger: the scale's dots grow as the photos do.
                        KueSettings.Scale("Photo size", 5, 6 - Prefs.columns, look) { Prefs.chooseColumns(6 - it) }
                        KueSettings.Note("Or pinch the photos with two fingers.", look)
                        KueSettings.Choices("Headings by", listOf("Day", "Month"), if (Prefs.byMonth) 1 else 0, look) {
                            Prefs.chooseByMonth(it == 1)
                        }
                        KueSettings.Toggle(
                            "Videos among the photos",
                            "Off: videos only in Albums › Videos.",
                            Prefs.videosInPhotos,
                            look,
                        ) {
                            Prefs.chooseVideosInPhotos(it)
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
                    KueSettings.Toggle("Update notice", "Says when a new KuePhotos is on.", allowed, look) {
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
                        "Android's own backup keeps these settings, and brings them back on a new phone.",
                        look,
                    )
                }

                // 6. Privacy and storage
                KueSettings.Group(
                    KueSettings.Icons.PRIVACY,
                    "Privacy and storage",
                    "Only to your own archive",
                    open == "privacy",
                    look,
                    { toggle("privacy") },
                ) {
                    KueSettings.Note(
                        "There is no KuePhotos server. Photos go only to the archive place you choose: your own Google account, computer or cloud storage. KuePhotos sees only the files it puts there. Home computer passwords stay on this phone, locked.",
                        look,
                    )
                    KueSettings.Toggle(
                        "Look inside my photos",
                        "Finds photos by what's in them, words in them and where they were. The looking is done on this phone. Off, what it found is forgotten.",
                        Seen.on,
                        look,
                    ) {
                        Seen.choose(it)
                    }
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
                                    Media.told = Updates.updateByHand(context) { Updates.doing = it }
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
                            clip?.setPrimaryClip(ClipData.newPlainText("KuePhotos report", Report.text(context)))
                            Media.told = "Report copied. Paste it where you want to send it."
                        }
                    }
                }
            }
        }
    }
}
