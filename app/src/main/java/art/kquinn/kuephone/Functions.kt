// v2027.1.1.1
package art.kquinn.kuephone

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.provider.AlarmClock
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

/**
 * Plain buttons for what a phone does. Each opens the phone's own app for the job, whichever that is, and is a small
 * panel like Camera: held, it is sized, moved and dressed.
 */
object Functions {
    private class Kind(val name: String, val icon: String)

    private val kinds: Map<String, Kind> =
        linkedMapOf(
            "fn_phone" to Kind("Phone", PhoneIcons.CALL),
            "fn_messages" to Kind("Messages", PhoneIcons.MESSAGE),
            "fn_contacts" to Kind("Contacts", PhoneIcons.CONTACT),
            Voice.KEY to Kind("Voice", KueSettings.Icons.MIC),
            Voice.READ to Kind("Read out", "M4 5h16v11H9l-5 4zM8 9.5v2M11 8v5M14 9v3M17 9.8v1.4"),
            Sos.KEY to Kind("SOS", Sos.ICON),
            "fn_photos" to Kind("Photos", KueSettings.Icons.PHOTO),
            "fn_web" to Kind("Internet", KueSettings.Icons.WEB),
            AI to
                Kind(
                    "Ask AI",
                    "M4 4.5h16v12H9.5L4 20.5zM12 6.7l1.1 2.7 2.7 1.1-2.7 1.1L12 14.3l-1.1-2.7-2.7-1.1 2.7-1.1z",
                ),
            "fn_email" to Kind("Email", "M3.5 6h17v12.5h-17zM4 6.5l8 6.5 8-6.5"),
            "fn_calendar" to Kind("Calendar", KueSettings.Icons.CALENDAR),
            "fn_alarms" to
                Kind(
                    "Alarms",
                    "M12 20.5a7 7 0 1 0 0-14 7 7 0 0 0 0 14zM12 10v3.5l2.5 1.5M3.5 6.5l3-2.5M20.5 6.5l-3-2.5M7.5 19l-1.5 2M16.5 19l1.5 2",
                ),
            "fn_sums" to
                Kind(
                    "Calculator",
                    "M6 3.5h12v17H6zM9 7h6v3H9zM9 13.5v.01M12 13.5v.01M15 13.5v.01M9 17v.01M12 17v.01M15 17v.01",
                ),
            "fn_torch" to Kind("Torch", "M8 3.5h8v4l-2 3.5v9.5h-4V11L8 7.5zM8 7.5h8M12 13v2"),
            "fn_maps" to
                Kind(
                    "Maps",
                    "M12 21c4-4.2 6.5-7.8 6.5-11.2a6.5 6.5 0 0 0-13 0C5.5 13.2 8 16.8 12 21zM12 12.2a2.4 2.4 0 1 0 0-4.8 2.4 2.4 0 0 0 0 4.8z",
                ),
            "fn_music" to Kind("Music", KueSettings.Icons.MUSIC),
            "fn_files" to Kind("Files", PhoneIcons.FOLDER),
            "fn_wifi" to
                Kind("Wi-Fi", "M2 9a15 15 0 0 1 20 0M5 12.5a10 10 0 0 1 14 0M8.5 16a5 5 0 0 1 7 0M12 19.5h.01"),
            "fn_bluetooth" to Kind("Bluetooth", "M7 7l10 10-5 4V3l5 4L7 17"),
            Sim.KEY to Kind("SIM card", Sim.ICON),
            "fn_store" to Kind("App store", "M5 8h14l-1 12.5H6zM9 8V6.5a3 3 0 0 1 6 0V8"),
            "fn_apps" to Kind("All apps", PhoneIcons.APPS),
            "fn_notes" to Kind("Notifications", KueSettings.Icons.NOTICES),
            "fn_quick" to Kind("Quick settings", "M4 7h9M17 7h3M15 5v4M4 12h3M11 12h9M9 10v4M4 17h10M18 17h2M16 15v4"),
            "fn_recents" to Kind("Recents", "M8.5 4H20v11.5M4 8.5h11.5V20H4z"),
            "fn_lock" to Kind("Lock", KueSettings.Icons.LOCK),
            "fn_shot" to Kind("Screenshot", "M4 8.5V4h4.5M15.5 4H20v4.5M20 15.5V20h-4.5M8.5 20H4v-4.5M9 9h6v6H9z"),
            "fn_power" to Kind("Power", "M12 3.5v8M7.2 6.3a7.6 7.6 0 1 0 9.6 0"),
            "fn_pages" to Kind("Pages", "M3.5 7.5H7v9H3.5zM9.5 5h5v14h-5zM17 7.5h3.5v9H17z"),
            "fn_feed" to Kind("Feed", KueSettings.Icons.VIEW_PICTURES),
        )

    /** The ones that do what a gesture can. */
    private val actions =
        mapOf(
            "fn_apps" to Actions.ALL_APPS,
            "fn_notes" to Actions.NOTIFICATIONS,
            "fn_quick" to Actions.QUICK_SETTINGS,
            "fn_recents" to Actions.RECENTS,
            "fn_lock" to Actions.LOCK,
            "fn_shot" to Actions.SCREENSHOT,
            "fn_power" to Actions.POWER,
            "fn_pages" to Actions.OVERVIEW,
            "fn_feed" to Actions.FEED,
        )

    val KEYS: Set<String>
        get() = kinds.keys

    fun name(key: String): String? = kinds[key]?.name

    fun icon(key: String): String? = kinds[key]?.icon

    private const val TORCH = "fn_torch"
    const val AI = "fn_ai"

    /** Does what button [key] is for. */
    fun go(context: Context, key: String) {
        fun main(category: String) = Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category)
        fun view(uri: String) = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
        when (key) {
            "fn_phone" -> Calls.tapped(context) { phone(context) }
            "fn_phone_only" ->
                app(
                    context,
                    runCatching {
                        context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
                    }
                        .getOrNull(),
                ) || first(context, key, null, Intent(Intent.ACTION_DIAL))
            "fn_messages" ->
                if (Texts.on) Texts.open(context)
                else
                    app(
                        context,
                        runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull(),
                    ) || first(context, key, Categories.ROLE_MESSAGING, main(Intent.CATEGORY_APP_MESSAGING))
            "fn_contacts" ->
                first(
                    context,
                    key,
                    Categories.ROLE_CONTACTS,
                    main(Intent.CATEGORY_APP_CONTACTS),
                    Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI),
                )
            "fn_photos" ->
                first(
                    context,
                    key,
                    Categories.ROLE_GALLERY,
                    main(Intent.CATEGORY_APP_GALLERY),
                    Intent(Intent.ACTION_VIEW, MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
                )
            // The phone's own choice of browser, opened as it was left.
            "fn_web" ->
                app(context, handler(context, view("https://example.com"))) ||
                    first(context, key, null, main(Intent.CATEGORY_APP_BROWSER), view("https://www.google.com"))
            "fn_email" -> first(context, key, Categories.ROLE_EMAIL, main(Intent.CATEGORY_APP_EMAIL))
            "fn_calendar" -> first(context, key, Categories.ROLE_CALENDAR, main(Intent.CATEGORY_APP_CALENDAR))
            "fn_alarms" -> first(context, key, null, Intent(AlarmClock.ACTION_SHOW_ALARMS))
            "fn_sums" -> first(context, key, Categories.ROLE_CALCULATOR, main(Intent.CATEGORY_APP_CALCULATOR))
            "fn_maps" -> first(context, key, Categories.ROLE_MAPS, main(Intent.CATEGORY_APP_MAPS))
            "fn_music" -> first(context, key, Categories.ROLE_MUSIC, main(Intent.CATEGORY_APP_MUSIC))
            "fn_files" -> first(context, key, Categories.ROLE_FILES, main("android.intent.category.APP_FILES"))
            "fn_store" -> first(context, key, Categories.ROLE_MARKET, main(Intent.CATEGORY_APP_MARKET))
            "fn_wifi" -> first(context, key, null, Intent(Settings.ACTION_WIFI_SETTINGS))
            "fn_bluetooth" -> first(context, key, null, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            TORCH -> torch(context)
            AI -> ai(context)
            Voice.KEY -> Voice.start(context)
            // With nobody chosen yet there is nobody to ring: that comes first.
            Sos.KEY -> if (Sos.people.isEmpty()) Nav.sheet = Sheet.Sos else Sos.start(context)
            Voice.READ -> Voice.start(context, VoiceWords.Ask.Read)
            Sim.KEY -> Nav.sheet = Sheet.Sim
            in actions -> Actions.act(context, actions.getValue(key))
        }
    }

    /** The phone's own calling app. */
    fun phone(context: Context) {
        if (Dialler.on) Dialler.open(context) else go(context, "fn_phone_only")
    }

    // Speaking to an AI

    /** Each AI's own website, for a phone without its app. */
    private val aiSites =
        mapOf(
            "com.anthropic.claude" to "https://claude.ai/new",
            "com.openai.chatgpt" to "https://chatgpt.com/",
            "com.google.android.apps.bard" to "https://gemini.google.com/app",
            "ai.perplexity.app.android" to "https://www.perplexity.ai/",
            "com.microsoft.copilot" to "https://copilot.microsoft.com/",
        )

    /** What opens [pkg] ready to be spoken to, if it says it can be; else null. */
    private fun talk(context: Context, pkg: String): Intent? =
        listOf(Intent.ACTION_VOICE_COMMAND, Intent.ACTION_ASSIST)
            .map { Intent(it).setPackage(pkg) }
            .firstOrNull { handler(context, it) == pkg }

    /**
     * Opens the chosen AI: its app, ready to listen when that is wanted and it can, or its website. Asks which the
     * first time.
     */
    private fun ai(context: Context): Boolean {
        val pkg = Phone.aiApp
        if (pkg.isEmpty()) {
            Nav.sheet = Sheet.AiPick
            return true
        }
        val e = Apps.byKey.values.firstOrNull { it.pkg == pkg && !it.otherProfile }
        if (e == null) {
            val site = aiSites[pkg]
            if (site == null) {
                Nav.sheet = Sheet.AiPick
                return false
            }
            return runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(site)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
                .isSuccess
        }
        val listen = if (Phone.aiTalk) talk(context, pkg) else null
        if (listen == null) {
            Apps.open(context, e.key)
            return true
        }
        val go = {
            if (runCatching { context.startActivity(listen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
                Apps.open(context, e.key)
        }
        if (e.key in Phone.locked) Guard.ask("Open " + e.label) { go() } else go()
        return true
    }

    /**
     * What button [key] opens when that is the person's own choice: its name, what it is now, and the sheet to change
     * it.
     */
    class Behind(
        val name: String,
        val now: String,
        val icon: String,
        val sheet: Sheet,
        /** Under a small sign, where the button itself is in view. */
        val short: String = name,
    )

    fun behind(key: String?): Behind? =
        when {
            People.idOf(key) != null ->
                People.idOf(key)?.let { id ->
                    val name = People.name(key.orEmpty()).orEmpty()
                    Behind(
                        "Calls and ringtone",
                        Calls.nameOf(Calls.byOf(id)),
                        PhoneIcons.CALL,
                        Sheet.Person(id, name),
                        "Calls",
                    )
                }
            key == AI ->
                Behind(
                    "Which AI",
                    Phone.aiApp.let { pkg ->
                        if (pkg.isEmpty()) "Not chosen"
                        else Search.AI.toMap()[pkg] ?: Apps.all.firstOrNull { it.pkg == pkg }?.label ?: "Chosen"
                    },
                    kinds.getValue(AI).icon,
                    Sheet.AiPick,
                )
            key == "fn_phone" && Calls.apps().isNotEmpty() ->
                Behind("Call with", Calls.nameOf(Phone.callBy), PhoneIcons.CALL, Sheet.CallWith(true))
            key == Voice.KEY || key == Voice.READ ->
                Behind("Voice settings", Voice.now(), KueSettings.Icons.GEAR, Sheet.Voice, "Settings")
            key == Sos.KEY -> Behind("SOS settings", Sos.now(), KueSettings.Icons.GEAR, Sheet.Sos, "Settings")
            else -> null
        }

    /** Which AI the button opens: the AI apps on the phone, then the rest by their websites. */
    @Composable
    fun AiPick() {
        val context = LocalContext.current
        Sheets.Frame("Ask AI opens", { Sheets.Emblem(kinds.getValue(AI).icon) }) {
            val known = Search.AI.toMap()
            val here =
                Apps.all
                    .filter { !it.otherProfile && (it.pkg in known || it.pkg in Categories.AI_APPS) }
                    .distinctBy { it.pkg }
                    .sortedBy { e -> Search.AI.indexOfFirst { it.first == e.pkg }.let { if (it < 0) 99 else it } }
            fun pick(pkg: String, name: String) {
                Phone.chooseAi(pkg)
                Ui.say("Ask AI opens $name")
            }
            for (e in here) More.ChoiceRow(e.label, Phone.aiApp == e.pkg, picture = { AppIcon(e.key, 32.dp) }) {
                pick(e.pkg, e.label)
            }
            for ((pkg, name) in Search.AI) if (here.none { it.pkg == pkg })
                More.ChoiceRow(
                    name,
                    Phone.aiApp == pkg,
                    "Opens its website",
                    picture = { KueSettings.Icon(KueSettings.Icons.WEB, 26.dp, K.KueBlue) },
                ) {
                    pick(pkg, name)
                }
            val chosen = here.firstOrNull { it.pkg == Phone.aiApp }
            if (chosen != null && remember(chosen.pkg) { talk(context, chosen.pkg) != null })
                KueSettings.Toggle("Start by talking", "Off: opens it to type.", Phone.aiTalk, K.look) {
                    Phone.chooseAiTalk(it)
                }
        }
    }

    /** The one app that opens [i], or null when there is none or Android would ask which. */
    private fun handler(context: Context, i: Intent): String? = runCatching {
        context.packageManager.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
    }
        .getOrNull()
        ?.takeIf { it != "android" }

    /** Opens app [pkg] as its own icon would (a locked one asks first). */
    private fun app(context: Context, pkg: String?): Boolean {
        val e = Apps.byKey.values.firstOrNull { it.pkg == pkg && !it.otherProfile } ?: return false
        Apps.open(context, e.key)
        return true
    }

    /** The first of [tries] the phone can do, else any app that says it does [role]. */
    private fun first(context: Context, key: String, role: String?, vararg tries: Intent): Boolean {
        for (i in tries) {
            val pkg = handler(context, i)
            // One with its own icon on the phone, and nothing more to be asked of it than to open.
            if (i.action == Intent.ACTION_MAIN && app(context, pkg)) return true
            val e = Apps.byKey.values.firstOrNull { it.pkg == pkg && !it.otherProfile }
            if (e != null && e.key in Phone.locked) {
                Guard.ask("Open " + e.label) {
                    runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                return true
            }
            if (runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return true
        }
        val e = if (role == null) null else Apps.byKey.values.firstOrNull { role in it.roles && !it.otherProfile }
        if (e != null) {
            Apps.open(context, e.key)
            return true
        }
        Ui.say("No app for " + name(key.removeSuffix("_only")) + " on this phone")
        return false
    }

    // What is waiting

    /** The apps whose notifications button [key] tells of: the ones it would open. */
    private fun appsOf(context: Context, key: String): List<String> {
        fun main(category: String, role: String): List<String> =
            handler(context, Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, category))?.let { listOf(it) }
                ?: Apps.all.filter { role in it.roles && !it.otherProfile }.map { it.pkg }.distinct()
        return when (key) {
            "fn_phone" ->
                listOfNotNull(
                    runCatching {
                        context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
                    }
                        .getOrNull()
                )
            "fn_messages" -> listOfNotNull(runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull())
            "fn_email" -> main(Intent.CATEGORY_APP_EMAIL, Categories.ROLE_EMAIL)
            "fn_calendar" -> main(Intent.CATEGORY_APP_CALENDAR, Categories.ROLE_CALENDAR)
            AI -> listOf(Phone.aiApp).filter { it.isNotEmpty() }
            else -> emptyList()
        }
    }

    /** The apps whose notifications button [key] tells of, read again when they can have changed. */
    @Composable
    fun tells(key: String): List<String> {
        if (key !in KEYS) return emptyList()
        val context = LocalContext.current
        return remember(key, Nav.resumes, Phone.aiApp, Apps.all) {
            Dots.look(context)
            appsOf(context, key).also { told[key] = it }
        }
    }

    /** What [tells] last found for each button on show. */
    private val told = HashMap<String, List<String>>()

    /** Whether button [key] has a count that is other apps' notifications. */
    fun counts(key: String): Boolean = Phone.dots && told[key].orEmpty().any { Dots.countOf(it) > 0 }

    /** How many are waiting behind button [key]: missed calls, messages, emails. */
    @Composable
    fun waiting(key: String): Int {
        if (!Phone.dots || key !in KEYS) return 0
        if (key == Voice.READ) return Messages.waiting.size
        // What Voice will offer to read out when it is tapped.
        if (key == Voice.KEY) return Messages.unheard().size
        return tells(key).sumOf { Dots.countOf(it) }
    }

    // The torch

    private var torchOn by mutableStateOf(false)

    /** The camera whose light is the torch, or null on a phone with none. */
    private fun light(context: Context): String? = runCatching {
        val m = context.getSystemService(CameraManager::class.java)
        m.cameraIdList.firstOrNull {
            m.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        }
    }
        .getOrNull()

    private fun torch(context: Context): Boolean {
        val id = light(context)
        if (id == null) {
            Ui.say("This phone has no torch")
            return false
        }
        val on = !torchOn
        val done = runCatching { context.getSystemService(CameraManager::class.java).setTorchMode(id, on) }.isSuccess
        if (done) torchOn = on else Ui.say("The torch can't be used while the camera is open")
        return done
    }

    /**
     * Whether the phone's torch is lit, from here or anywhere else. One lit from here goes out when KuePhone closes.
     * Asks Android, which answers in a moment: not for the main thread.
     */
    fun torchIsLit(context: Context): Boolean {
        val thread = HandlerThread("torch").apply { start() }
        val lit = AtomicBoolean()
        val heard =
            object : CameraManager.TorchCallback() {
                override fun onTorchModeChanged(camera: String, on: Boolean) {
                    if (on) lit.set(true)
                }
            }
        runCatching {
            val cameras = context.getSystemService(CameraManager::class.java)
            cameras.registerTorchCallback(heard, Handler(thread.looper))
            SystemClock.sleep(300)
            cameras.unregisterTorchCallback(heard)
        }
        thread.quitSafely()
        return lit.get()
    }

    /** Whether button [key] is on now: the torch, lit from here or anywhere else. */
    @Composable
    fun lit(key: String): Boolean {
        if (key != TORCH) return false
        val context = LocalContext.current
        DisposableEffect(Unit) {
            val m = runCatching { context.getSystemService(CameraManager::class.java) }.getOrNull()
            val id = light(context)
            val c =
                object : CameraManager.TorchCallback() {
                    override fun onTorchModeChanged(camera: String, on: Boolean) {
                        if (camera == id) torchOn = on
                    }

                    override fun onTorchModeUnavailable(camera: String) {
                        if (camera == id) torchOn = false
                    }
                }
            if (id != null) runCatching { m?.registerTorchCallback(c, Handler(Looper.getMainLooper())) }
            onDispose { runCatching { m?.unregisterTorchCallback(c) } }
        }
        return torchOn
    }

    // Choosing them

    internal fun iconOf(key: String): String =
        icon(key)
            ?: when (key) {
                Panels.SEARCH -> KueSettings.Icons.SEARCH
                Panels.CAMERA -> KueCard.CAMERA
                Panels.SETTINGS -> KueSettings.Icons.GEAR
                else -> "M3 8h15v8H3zM20.5 10.5v3M5.5 10.5v3M8.5 10.5v3M11.5 10.5v3"
            }

    /** Whether [key] is a button with a drawing on it, which could be another. */
    fun drawn(key: String): Boolean =
        key in KEYS || key == Panels.SEARCH || key == Panels.CAMERA || key == Panels.SETTINGS

    fun isTorch(key: String): Boolean = key == TORCH

    fun hasTorch(context: Context): Boolean = light(context) != null

    /** The buttons to tick on or off in the dock. Each goes on or comes off as it is tapped. */
    @Composable
    fun Pick() {
        val context = LocalContext.current
        val torch = remember { light(context) != null }
        Sheets.Frame("Buttons in the dock", { Sheets.Emblem(PhoneIcons.CALL) }) {
            val page = Layout.DOCK_PAGE
            val l = Store.layout
            val here =
                l.widgets
                    .filter { it.page == page }
                    .mapNotNull { w -> l.panelWidgets[w.widgetId]?.let { it to w.widgetId } }
                    .toMap()
            val all =
                listOf("fn_phone", "fn_messages", "fn_contacts", Panels.CAMERA, Voice.KEY, Voice.READ, Sos.KEY) +
                    (KEYS -
                        setOf("fn_phone", "fn_messages", "fn_contacts", Voice.KEY, Voice.READ, Sos.KEY) -
                        (if (torch) emptySet() else setOf(TORCH))) +
                    listOf(Panels.SEARCH, Panels.SETTINGS, Panels.BATTERY)
            // The circles need Android's yes, once.
            val allowed = remember(Nav.resumes) { Dots.allowed(context) }
            if (!allowed || !Phone.dots)
                Sheets.LinkRow("Show missed calls and new messages on them", picture = { Home.Badge(1) }) {
                    Phone.chooseDots(true)
                    if (!allowed) Dots.ask(context)
                }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                for (row in all.chunked(4)) Row(Modifier.fillMaxWidth()) {
                    for (k in row) {
                        val on = here[k]
                        Column(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(
                                    role = Role.Checkbox,
                                    onClickLabel = (if (on != null) "Take off " else "Add ") + Panels.name(k),
                                ) {
                                    if (on != null) Store.update { it.takeOff(on) }
                                    else
                                        Store.update {
                                            it.addPanelWidget(k, page).let { m ->
                                                m.intoDock(m.panelWidgets.keys.min())
                                            }
                                        }
                                }
                                .padding(vertical = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
                                KueSettings.Icon(iconOf(k), 26.dp, if (on != null) K.Accent else K.Ink)
                                if (on != null)
                                    Box(
                                        Modifier.align(Alignment.TopEnd)
                                            .size(18.dp)
                                            .clip(CircleShape)
                                            .background(K.Accent),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        KueSettings.Icon(KueSettings.Icons.TICK, 12.dp, K.OnAccent, 3f)
                                    }
                            }
                            Spacer(Modifier.height(2.dp))
                            Words(
                                Panels.name(k),
                                12,
                                if (on != null) K.Accent else K.Ink,
                                modifier = Modifier.fillMaxWidth(),
                                centre = true,
                            )
                        }
                    }
                    repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            // What the ones put on open, to change at any time.
            for (k in here.keys) behind(k)?.let { b -> KueSettings.Go(b.name, b.now, K.look) { Nav.sheet = b.sheet } }
        }
    }
}

/** How tall a button starts in the dock. */
const val DOCK_BUTTON_DP = 72

/** How many buttons share one line of the dock. */
const val DOCK_LINE = 6
/** The least of its line a button in the dock keeps, in hundredths. */
private const val DOCK_LEAST = 12

/**
 * Widget [id] in the dock: no taller than the dock takes, and a small button beside the others, all sharing the line up
 * to six. The others give up what it needs.
 */
fun Layout.intoDock(id: Int): Layout {
    val w = widgets.firstOrNull { it.widgetId == id } ?: return this
    val l = if (w.page == Layout.DOCK_PAGE) this else placeWidget(id, Layout.DOCK_PAGE, null)
    if (!dockButton(w))
        return l.copy(
            widgets =
                l.widgets.map {
                    if (it.widgetId == id) it.onRows().copy(heightDp = minOf(it.heightDp, Layout.DOCK_WIDGET_DP))
                    else it
                }
        )
    val there = l.widgets.filter { it.page == Layout.DOCK_PAGE }
    val mates = there.filter { it.widgetId != id && dockButton(it) }
    val tall = mates.maxOfOrNull { it.heightDp } ?: DOCK_BUTTON_DP
    return l.copy(
            widgets =
                l.widgets.map {
                    if (it.widgetId == id)
                        it.onRows()
                            .copy(
                                heightDp = tall,
                                widthPct = minOf(25, 100 / minOf(mates.size + 1, DOCK_LINE)),
                                row = -1,
                                col = -1,
                            )
                    else it
                }
        )
        .shareDock(id)
        .let { m ->
            mates
                .firstOrNull { shapes(it.widgetId) }
                ?.takeIf { shapes(id) }
                ?.let { o -> m.withStyle(id) { s -> s.copy(shape = m.styleFor(o.widgetId).shape) } } ?: m
        }
}

/** Whether button [id] has a shape of its own to choose (a person's photo is always round). */
private fun Layout.shapes(id: Int): Boolean =
    panelWidgets[id] in Panels.BUTTONS && People.idOf(panelWidgets[id]) == null

/**
 * The dock's buttons one height and one shape, button [id]'s, so they sit in the dock as one row and fit its ends.
 * Unchanged when [id] isn't a dock button.
 */
fun Layout.levelDock(id: Int): Layout {
    val me = widgets.firstOrNull { it.widgetId == id && it.page == Layout.DOCK_PAGE } ?: return this
    if (!dockAllButtons()) return this
    val shape = if (shapes(id)) styleFor(id).shape else null
    val there = widgets.filter { it.page == Layout.DOCK_PAGE }
    return there.fold(
        copy(widgets = widgets.map { if (it.page == Layout.DOCK_PAGE) it.copy(heightDp = me.heightDp) else it })
    ) { l, w ->
        if (shape == null || !shapes(w.widgetId) || styleFor(w.widgetId).shape == shape) l
        else l.withStyle(w.widgetId) { it.copy(shape = shape) }
    }
}

/** The Voice button in the dock, unless there is one somewhere already. */
fun Layout.withVoice(): Layout =
    if (Voice.KEY in panelWidgets.values) this
    else addPanelWidget(Voice.KEY, Layout.DOCK_PAGE).let { l -> l.intoDock(l.panelWidgets.keys.min()) }

private fun Layout.dockButton(w: WidgetSlot) = panelWidgets[w.widgetId] in Panels.BUTTONS

/** The names of the dock's buttons that show theirs. */
fun Layout.dockWords(): List<String> =
    widgets
        .filter { it.page == Layout.DOCK_PAGE && dockButton(it) && styleFor(it.widgetId).word }
        .map { Panels.name(panelWidgets.getValue(it.widgetId)) }

/** Whether the dock's widgets are all buttons, which share its lines. */
fun Layout.dockAllButtons(): Boolean =
    widgets.filter { it.page == Layout.DOCK_PAGE }.let { d -> d.isNotEmpty() && d.all { dockButton(it) } }

/**
 * The dock's line with button [id] on it made to fit: [id] keeps its width, as far as the others can still be seen, and
 * they share the rest.
 */
fun Layout.shareDock(id: Int): Layout {
    if (!dockAllButtons()) return this
    val line =
        widgets
            .filter { it.page == Layout.DOCK_PAGE }
            .chunked(DOCK_LINE)
            .firstOrNull { l -> l.any { it.widgetId == id } } ?: return this
    if (line.sumOf { it.widthPct } <= 100) return this
    val others = line.filter { it.widgetId != id }
    val own = line.first { it.widgetId == id }.widthPct.coerceAtMost(100 - DOCK_LEAST * others.size)
    val rest = 100 - own
    val was = others.sumOf { it.widthPct }
    // Each has the least, and what is over is shared by how wide they were.
    val over = rest - DOCK_LEAST * others.size
    val now = others.associate { it.widgetId to DOCK_LEAST + over * it.widthPct / was } + (id to own)
    return copy(widgets = widgets.map { w -> now[w.widgetId]?.let { w.copy(widthPct = it) } ?: w })
}

/**
 * Where each button on a line of the dock starts, in hundredths of it: [widths] and, where it has been put, its [at]
 * (below 0: nowhere in particular). None put anywhere: together in the middle. Otherwise each is where it was put,
 * moved only as far as it takes not to lie on the next or run off the end.
 */
fun dockPlaces(widths: List<Float>, at: List<Int>): List<Float> {
    val sum = widths.sum()
    var x = 0f
    if (sum >= 99.9f || at.all { it < 0 }) {
        x = ((100f - sum) / 2).coerceAtLeast(0f)
        return widths.map { w -> x.also { x += w } }
    }
    val out = widths.mapIndexed { i, w -> maxOf(x, at[i].toFloat()).also { x = it + w } }.toMutableList()
    var end = 100f
    for (i in out.indices.reversed()) {
        out[i] = minOf(out[i], end - widths[i]).coerceAtLeast(0f)
        end = out[i]
    }
    return out
}

/**
 * Button [id] let go in the dock with its middle at [middle] hundredths along: it stays there, drawn to the very middle
 * or an end when close to one, and the others stay where they are but for making way. Null when the dock isn't one line
 * of buttons.
 */
fun Layout.dropInDock(id: Int, middle: Float): Layout? {
    val was = widgets.filter { it.page == Layout.DOCK_PAGE }
    val starts = dockPlaces(was.map { it.widthPct.toFloat() }, was.map { it.col })
    val drawn = was.indices.associate { was[it].widgetId to starts[it] }
    val l = if (was.any { it.widgetId == id }) this else intoDock(id)
    val line = l.widgets.filter { it.page == Layout.DOCK_PAGE }
    if (!l.dockAllButtons() || line.size > DOCK_LINE) return null
    val me = line.first { it.widgetId == id }
    val mates = line.filter { it.widgetId != id }
    val before = mates.firstOrNull { (drawn[it.widgetId] ?: 0f) + it.widthPct / 2f > middle }
    val most = 100 - me.widthPct
    val left = Math.round(middle - me.widthPct / 2f).coerceIn(0, most)
    val put = if (abs(left - most / 2f) <= 4f) most / 2 else if (left <= 3) 0 else if (left >= most - 3) most else left
    return l.copy(
            widgets =
                l.widgets.map { w ->
                    if (w.widgetId == id) w.copy(col = put)
                    else drawn[w.widgetId]?.let { w.copy(col = Math.round(it)) } ?: w
                }
        )
        .placeWidget(id, Layout.DOCK_PAGE, before?.widgetId)
}

/**
 * Widget [id] in the dock just before [before], or last when that is null; one from a page is made a dock button first.
 */
fun Layout.orderDock(id: Int, before: Int?): Layout {
    val w = widgets.firstOrNull { it.widgetId == id } ?: return this
    val l = if (w.page == Layout.DOCK_PAGE) this else intoDock(id)
    return l.placeWidget(id, Layout.DOCK_PAGE, before)
}
