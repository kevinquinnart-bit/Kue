// v2026.12.31.2
package art.kquinn.kuemoney

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.fragment.app.FragmentActivity
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings: the same eight groups in the same order as every Kue app. */
object SettingsPage {
    /** Every setting, for Search all settings: group id, group name, section (if it has one), setting. */
    private val places =
        listOf(
            KueSettings.Place("account", "Account", null, "No account needed"),
            KueSettings.Place("app", "KueMoney", "Reminders", "Remind me before payments"),
            KueSettings.Place("app", "KueMoney", "Lock", "Lock with fingerprint, face or PIN"),
            KueSettings.Place("app", "KueMoney", "Lock", "Hide in recent apps and screenshots"),
            KueSettings.Place("app", "KueMoney", "Spending", "Read bank app notifications"),
            KueSettings.Place("app", "KueMoney", "Spending", "Your banks"),
            KueSettings.Place("app", "KueMoney", "Spending", "Where you bank"),
            KueSettings.Place("app", "KueMoney", "Spending", "Send it as a spreadsheet"),
            KueSettings.Place("app", "KueMoney", "Spending", "Clear all spending"),
            KueSettings.Place("app", "KueMoney", "Price watch", "Check watched prices each day"),
            KueSettings.Place("app", "KueMoney", "Joint budget", "Share the joint budget"),
            KueSettings.Place("backup", "Backup and sync", null, "Save a backup file"),
            KueSettings.Place("backup", "Backup and sync", null, "Bring back a backup file"),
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
        )

    @Composable
    fun Show(onOpen: (Screen) -> Unit, onBack: () -> Unit) {
        val context = LocalContext.current
        val activity = context as? FragmentActivity
        val scope = rememberCoroutineScope()
        val look = K.look
        // The backup file's password: kept only while this page is open, never saved.
        var password by remember { mutableStateOf("") }
        var password2 by remember { mutableStateOf("") }
        var clearing by rememberSaveable { mutableStateOf(false) }
        var jointPassword by remember { mutableStateOf("") }
        var jointPassword2 by remember { mutableStateOf("") }
        var jointPartner by rememberSaveable { mutableStateOf(JointSync.partner) }
        var stopping by rememberSaveable { mutableStateOf(false) }
        val saveFile =
            rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri
                ->
                if (uri != null)
                    scope.launch {
                        Money.told = "Saving the backup…"
                        val text = Books.everything()
                        val pw = password.toCharArray()
                        val ok =
                            withContext(Dispatchers.Default) {
                                runCatching {
                                        val bytes = Vault.lockWith(text, pw)
                                        context.contentResolver.openOutputStream(uri, "w")?.use { it.write(bytes) } !=
                                            null
                                    }
                                    .getOrDefault(false)
                            }
                        pw.fill(' ')
                        Money.told =
                            if (ok) "Backup saved. Keep the password safe: without it the file can't be opened."
                            else "Couldn't save the backup."
                    }
            }
        val openFile =
            rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null)
                    scope.launch {
                        Money.told = "Opening the backup…"
                        val pw = password.toCharArray()
                        val text =
                            withContext(Dispatchers.Default) {
                                runCatching { context.contentResolver.openInputStream(uri)?.use { it.readBytes() } }
                                    .getOrNull()
                                    ?.let { Vault.unlockWith(it, pw) }
                            }
                        pw.fill(' ')
                        Money.told =
                            when {
                                text == null ->
                                    "Couldn't open it: the password is wrong, or it isn't a KueMoney backup."
                                Books.bringBack(context, text) -> "Backup brought back."
                                else -> "That file isn't a KueMoney backup."
                            }
                    }
            }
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
                        "KueMoney needs no account and no bank login. What you type, and spending you bring in, stays on this phone, locked. Only a joint budget you choose to share leaves it.",
                        look,
                    )
                }

                // 2. KueMoney itself. Every automatic rule is one switch for the whole app, on to start.
                val count = Money.payments.count { !it.stopped }
                KueSettings.Group(
                    KueSettings.Icons.APP,
                    "KueMoney",
                    if (count == 1) "1 payment" else "$count payments",
                    open == "app",
                    look,
                    { toggle("app") },
                ) {
                    KueSettings.Section("Reminders", sectionOpen("app|Reminders"), look, { flip("app|Reminders") }) {
                        KueSettings.Toggle(
                            "Remind me before payments",
                            "A week and a day before yearly and quarterly ones, the day before the rest, and before a free trial ends.",
                            Money.remind,
                            look,
                        ) {
                            Money.chooseRemind(it)
                            Reminders.schedule(context)
                        }
                    }
                    KueSettings.Section("Lock", sectionOpen("app|Lock"), look, { flip("app|Lock") }) {
                        KueSettings.Toggle(
                            "Lock with fingerprint, face or PIN",
                            "Asked on opening, and after 30 seconds away. Your phone's own PIN always works too.",
                            Lock.on,
                            look,
                        ) { want ->
                            activity?.let { Lock.choose(it, want) { said -> Money.told = said } }
                        }
                        KueSettings.Toggle(
                            "Hide in recent apps and screenshots",
                            "KueMoney's pages show blank in Recent apps, and screenshots of it are blocked.",
                            Lock.hide,
                            look,
                        ) { want ->
                            activity?.let { Lock.chooseHide(it, want) }
                        }
                    }
                    KueSettings.Section("Spending", sectionOpen("app|Spending"), look, { flip("app|Spending") }) {
                        val reading = NoticeListener.allowed(context)
                        KueSettings.Toggle(
                            "Read bank app notifications",
                            "Only the ones that tell of a payment. Read on this phone; nothing is sent anywhere.",
                            reading,
                            look,
                        ) {
                            Lock.expectAway()
                            NoticeListener.openSettings(context)
                        }
                        if (!reading)
                            KueSettings.Note(
                                "If Android says it's a restricted setting: KueMoney's App info, the three dots at the top, Allow restricted settings, then try again.",
                                look,
                            )
                        Button("Your banks", icon = MoneyIcons.BANK) { onOpen(Screen.Banks) }
                        KueSettings.Fact("Where you bank", Books.area.name, look)
                        val ignored = Books.choices.ignoreApps
                        if (ignored.isNotEmpty())
                            KueSettings.Fact(
                                "Left out",
                                ignored.joinToString(", ") { NoticeListener.appName(context, it) },
                                look,
                            )
                        val asked = Books.choices.wordings.isNotEmpty() || Books.choices.useApps.isNotEmpty()
                        if (ignored.isNotEmpty() || asked)
                            Button("Ask me again about apps and notifications") {
                                Books.choose {
                                    it.copy(useApps = emptyList(), ignoreApps = emptyList(), wordings = emptyMap())
                                }
                                Money.told = "What you answered is forgotten."
                            }
                        KueSettings.Fact("Movements kept", Books.txns.size.toString(), look)
                        if (Books.txns.isNotEmpty()) {
                            Button("Send it as a spreadsheet", icon = MoreIcons.BARS) { AheadPage.sendTable(context) }
                            if (!clearing)
                                Button("Clear all spending", icon = KueSettings.Icons.BIN) { clearing = true }
                            else
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Button("Clear it all", main = true) {
                                        Books.clearSpending()
                                        clearing = false
                                        Money.told = "Spending cleared."
                                    }
                                    Button("Not now") { clearing = false }
                                }
                        }
                    }
                    KueSettings.Section(
                        "Joint budget",
                        sectionOpen("app|Joint budget"),
                        look,
                        { flip("app|Joint budget") },
                    ) {
                        KueSettings.Note(
                            "Share budget lines and payments marked Shared, or with your partner's name, with their phone. On an iPhone it opens as a web page they can put on the Home Screen. Locked with a password only you two know; your spending, cards, loans and scores stay on this phone.",
                            look,
                        )
                        if (!JointSync.ready())
                            KueSettings.Note(
                                "Not ready yet: the free online store it uses is still being set up.",
                                look,
                            )
                        else if (!JointSync.on) {
                            Bits.Field("Their name, as in Belongs to", jointPartner, "Maeve") {
                                jointPartner = it.take(30)
                            }
                            Parts.Password("Sharing password (8 or more)", jointPassword) {
                                jointPassword = it.take(64)
                            }
                            Parts.Password("Sharing password again", jointPassword2) { jointPassword2 = it.take(64) }
                            Button("Share the joint budget", main = true, icon = KueSettings.Icons.PLUS) {
                                when {
                                    jointPartner.isBlank() -> Money.told = "Type their name first."
                                    jointPassword.length < 8 -> Money.told = "Type a password of 8 or more."
                                    jointPassword != jointPassword2 -> Money.told = "The two passwords aren't the same."
                                    else -> {
                                        val pw = jointPassword
                                        jointPassword = ""
                                        jointPassword2 = ""
                                        Money.told = "Setting up sharing…"
                                        scope.launch(Dispatchers.IO) {
                                            val ok = JointSync.start(context, pw, jointPartner)
                                            withContext(Dispatchers.Main) {
                                                Money.told =
                                                    if (ok) "Sharing on. Send them the link."
                                                    else "Sharing on, but the first sync failed. It will try again."
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            KueSettings.Fact("Shared with", JointSync.partner, look)
                            KueSettings.Fact(
                                "Last synced",
                                if (JointSync.last > 0) DateUtils.getRelativeTimeSpanString(JointSync.last).toString()
                                else "Not yet",
                                look,
                            )
                            if (JointSync.problem.isNotEmpty()) KueSettings.Note(JointSync.problem, look)
                            Button("Send them the link", main = true, icon = KueSettings.Icons.OPEN) {
                                val text =
                                    "Our joint budget in KueMoney: " +
                                        JointSync.link(context) +
                                        "\n\nOpen it in Safari, tap Share, then Add to Home Screen. Open KueMoney from your Home Screen and type the password I give you."
                                runCatching {
                                    Lock.expectAway()
                                    context.startActivity(
                                        Intent.createChooser(
                                                Intent(Intent.ACTION_SEND)
                                                    .setType("text/plain")
                                                    .putExtra(Intent.EXTRA_TEXT, text),
                                                "Send the link",
                                            )
                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                }
                            }
                            KueSettings.Note(
                                "Tell them the password separately, by phone or in person, not in the same message.",
                                look,
                            )
                            Button("Sync now", icon = KueSettings.Icons.BACKUP) {
                                scope.launch(Dispatchers.IO) {
                                    val ok = JointSync.sync(context)
                                    withContext(Dispatchers.Main) {
                                        Money.told = if (ok) "Synced." else "Couldn't sync."
                                    }
                                }
                            }
                            if (!stopping) Button("Stop sharing", icon = KueSettings.Icons.BIN) { stopping = true }
                            else
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    Button("Stop and remove the shared copy", main = true) {
                                        stopping = false
                                        scope.launch(Dispatchers.IO) {
                                            JointSync.stop(context)
                                            withContext(Dispatchers.Main) {
                                                Money.told = "Sharing stopped. Your budget stays on this phone."
                                            }
                                        }
                                    }
                                    Button("Not now") { stopping = false }
                                }
                        }
                    }
                    KueSettings.Section(
                        "Price watch",
                        sectionOpen("app|Price watch"),
                        look,
                        { flip("app|Price watch") },
                    ) {
                        KueSettings.Toggle(
                            "Check watched prices each day",
                            "Fetches each watched item's page once a day and tells you when the price drops.",
                            Books.choices.watchDaily,
                            look,
                        ) { want ->
                            Books.choose { it.copy(watchDaily = want) }
                            PriceWatch.schedule(context)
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
                    KueSettings.Toggle("Notices", "Reminders, and when a new KueMoney is on.", allowed, look) {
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
                    "A locked backup file",
                    open == "backup",
                    look,
                    { toggle("backup") },
                ) {
                    KueSettings.Note(
                        "Your money is locked to this phone, so Android's own backup only keeps the look and reminder settings. To move to a new phone or keep a copy, save a backup file locked with a password of your own (8 or more letters and numbers), then bring it back on the new phone with the same password.",
                        look,
                    )
                    Parts.Password("Backup password", password) { password = it.take(64) }
                    Parts.Password("Password again (when saving a backup)", password2) { password2 = it.take(64) }
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Button("Save a backup file", icon = KueSettings.Icons.DOCUMENT) {
                            if (password.length < 8) Money.told = "Type a password of 8 or more first."
                            else if (password != password2) Money.told = "The two passwords aren't the same."
                            else {
                                Lock.expectAway()
                                saveFile.launch("KueMoney backup " + LocalDate.now() + ".kuemoney")
                            }
                        }
                    }
                    Button("Bring back a backup file", icon = KueSettings.Icons.BACKUP) {
                        if (password.isEmpty()) Money.told = "Type the backup's password first."
                        else {
                            Lock.expectAway()
                            openFile.launch(arrayOf("*/*"))
                        }
                    }
                    KueSettings.Note("Bringing a backup back replaces what's in KueMoney now.", look)
                }

                // 6. Privacy and storage
                KueSettings.Group(
                    KueSettings.Icons.PRIVACY,
                    "Privacy and storage",
                    "Locked on this phone",
                    open == "privacy",
                    look,
                    { toggle("privacy") },
                ) {
                    KueSettings.Note(
                        "There is no account. Starling is only reached if you link it, straight from this phone, with a token that can read and not pay. Bank apps' notifications are read only if you allow it, on this phone, and nothing is kept of any that isn't about money. Everything is kept on this phone, locked with a key held in the phone's own secure storage. KueMoney goes online only to check for a newer KueMoney, to fetch the pages of items on your price watch and, if you share a joint budget, to keep it in a locked online store. Discount code searches open in your browser.",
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
                                    Money.told = Updates.updateByHand(context) { Updates.doing = it }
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
                            clip?.setPrimaryClip(ClipData.newPlainText("KueMoney report", Report.text(context)))
                            Money.told = "Report copied. Paste it where you want to send it."
                        }
                    }
                }
            }
        }
    }
}
