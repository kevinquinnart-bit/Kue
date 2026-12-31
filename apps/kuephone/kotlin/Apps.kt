// v2026.12.31
package art.kquinn.kuephone

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import android.os.UserHandle
import android.provider.MediaStore
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kue.base.Phone as IPhone

/** One app that can be opened: its key, the name shown, and the address it answers to. */
data class AppEntry(
    val key: String,
    val label: String,
    val pkg: String,
    val component: ComponentName = ComponentName(pkg, "$pkg.App"),
    val user: UserHandle = UserHandle,
    val otherProfile: Boolean = false,
    val installedAt: Long = 0,
    val declared: Int = -1,
    val game: Boolean = false,
    val browser: Boolean = false,
    /** What it is for (Categories.ROLE_*), for sorting it into a folder. */
    val roles: Set<String> = emptySet(),
)

/**
 * The apps an iPhone lets another app open: those with an address of their own, when they are there. It keeps the list
 * of all its apps, and their icons, to itself, so each is shown by a drawing of what it is for, or its first letter.
 */
object Apps {
    /** What is known of one: its name on Android, for the folders; its name; its address; its drawing. */
    private class One(
        val pkg: String,
        val name: String,
        val door: String,
        val icon: String? = null,
        val role: String? = null,
        /** Comes with every iPhone, so it isn't asked after. */
        val always: Boolean = false,
        val kue: Int = 0,
        val browser: Boolean = false,
    )

    private const val CLOCK = "M12 21a9 9 0 1 0 0-18 9 9 0 0 0 0 18zM12 7v5l3.5 2"
    private const val NOTE = "M5 4h14v11l-5 5H5zM14 20v-5h5M8 8h8M8 11.5h6"
    private const val LIST = "M5 7h.01M5 12h.01M5 17h.01M9 7h10M9 12h10M9 17h10"
    private const val SUN =
        "M12 16a4 4 0 1 0 0-8 4 4 0 0 0 0 8zM12 2.5v2.5M12 19v2.5M2.5 12H5M19 12h2.5M5 5l2 2M17 17l2 2"
    private const val WALLET = "M4 7h15v12H4zM4 7l11-3v3M15 13h4"
    private const val MAIL = "M3.5 6h17v12.5h-17zM4 6.5l8 6.5 8-6.5"
    private const val VIDEO = "M4 6h11v12H4zM15 10.5l5-3v9l-5-3"
    private const val BOOK = "M5 4h6a2 2 0 0 1 2 2v14a2 2 0 0 0-2-2H5zM19 4h-4a2 2 0 0 0-2 2v14a2 2 0 0 1 2-2h4z"
    private const val POD = "M12 13a2 2 0 1 0 0-4 2 2 0 0 0 0 4zM12 14v6M7.5 15a6 6 0 1 1 9 0M10.5 20h3"

    private fun kue(name: String, picture: Int) =
        One("art.kquinn." + name.lowercase(), name, name.lowercase() + "://", kue = picture)

    private val known: List<One> by lazy {
        listOf(
            One("com.apple.mobilephone", "Phone", "", GroupIcons.PHONE, Categories.ROLE_DIAL, true),
            One("com.apple.MobileSMS", "Messages", "sms:", PhoneIcons.MESSAGE, Categories.ROLE_SMS, true),
            One("com.apple.browser", "Internet", "https://www.google.com/", GroupIcons.BROWSER, null, true, 0, true),
            One(
                "com.apple.mobileslideshow",
                "Photos",
                "photos-redirect://",
                KueSettings.Icons.PHOTO,
                Categories.ROLE_GALLERY,
                true,
            ),
            One("com.apple.Maps", "Maps", "https://maps.apple.com/", GroupIcons.TRAVEL, Categories.ROLE_MAPS, true),
            One("com.apple.mobilemail", "Mail", "message://", MAIL, Categories.ROLE_EMAIL, true),
            One(
                "com.apple.mobilecal",
                "Calendar",
                "calshow://",
                KueSettings.Icons.CALENDAR,
                Categories.ROLE_CALENDAR,
                true,
            ),
            One("com.apple.Music", "Music", "music://", KueSettings.Icons.MUSIC, Categories.ROLE_MUSIC, true),
            One(
                "com.apple.AppStore",
                "App Store",
                "itms-apps://apps.apple.com/",
                GroupIcons.SHOPPING,
                Categories.ROLE_MARKET,
                true,
            ),
            One("com.apple.facetime", "FaceTime", "facetime://", VIDEO, Categories.ROLE_DIAL, true),
            One("com.apple.podcasts", "Podcasts", "podcasts://", POD, Categories.ROLE_AUDIO, true),
            One("com.apple.shortcuts", "Shortcuts", "shortcuts://", PhoneIcons.APPS, Categories.ROLE_FILES, true),
            One("com.apple.mobilenotes", "Notes", "mobilenotes://", NOTE, Categories.ROLE_PDF),
            One("com.apple.reminders", "Reminders", "x-apple-reminderkit://", LIST, Categories.ROLE_CALENDAR),
            One("com.apple.DocumentsApp", "Files", "shareddocuments://", PhoneIcons.FOLDER, Categories.ROLE_FILES),
            One("com.apple.Health", "Health", "x-apple-health://", GroupIcons.HEALTH, Categories.ROLE_FITNESS, true),
            One("com.apple.Passbook", "Wallet", "shoebox://", WALLET, Categories.ROLE_FILES),
            One("com.apple.mobiletimer", "Clock", "clock-alarm://", CLOCK, Categories.ROLE_CALCULATOR),
            One("com.apple.weather", "Weather", "weather://", SUN, Categories.ROLE_WEATHER),
            One("com.apple.tv", "TV", "videos://", VIDEO, Categories.ROLE_VIDEO),
            One("com.apple.iBooks", "Books", "ibooks://", BOOK, Categories.ROLE_PDF),
            kue("KueTV", R.drawable.kue_app_tv),
            kue("KueSounds", R.drawable.kue_app_sounds),
            kue("KueVault", R.drawable.kue_app_vault),
            kue("KuePhotos", R.drawable.kue_app_photos),
            kue("KueHome", R.drawable.kue_app_home),
            kue("KueCar", R.drawable.kue_app_car),
            kue("KueBooks", R.drawable.kue_app_books),
            kue("KueMoney", R.drawable.kue_app_money),
            kue("KueHealth", R.drawable.kue_app_health),
            kue("KueTools", R.drawable.kue_app_tools),
            kue("KueDiary", R.drawable.kue_app_diary),
            kue("KueGo", R.drawable.kue_app_go),
            One("com.whatsapp", "WhatsApp", "whatsapp://"),
            One("com.facebook.orca", "Messenger", "fb-messenger://"),
            One("org.telegram.messenger", "Telegram", "tg://"),
            One("org.thoughtcrime.securesms", "Signal", "sgnl://"),
            One("com.facebook.katana", "Facebook", "fb://"),
            One("com.instagram.android", "Instagram", "instagram://"),
            One("com.twitter.android", "X", "twitter://"),
            One("com.zhiliaoapp.musically", "TikTok", "tiktok://"),
            One("com.snapchat.android", "Snapchat", "snapchat://"),
            One("com.linkedin.android", "LinkedIn", "linkedin://"),
            One("com.google.android.youtube", "YouTube", "youtube://"),
            One("com.spotify.music", "Spotify", "spotify://"),
            One("com.netflix.mediaclient", "Netflix", "nflx://"),
            One("com.amazon.avod.thirdpartyclient", "Prime Video", "aiv://"),
            One("com.google.android.apps.maps", "Google Maps", "comgooglemaps://"),
            One("com.waze", "Waze", "waze://"),
            One("com.google.android.gm", "Gmail", "googlegmail://"),
            One("com.android.chrome", "Chrome", "googlechrome://", null, null, false, 0, true),
            One("com.google.android.apps.docs", "Google Drive", "googledrive://"),
            One("com.google.android.apps.photos", "Google Photos", "googlephotos://"),
            One("com.microsoft.office.outlook", "Outlook", "ms-outlook://"),
            One("com.microsoft.teams", "Teams", "msteams://"),
            One("us.zoom.videomeetings", "Zoom", "zoomus://"),
            One("com.ubercab", "Uber", "uber://"),
            One("com.amazon.mShop.android.shopping", "Amazon", "com.amazon.mobile.shopping://"),
            One("com.ebay.mobile", "eBay", "ebay://"),
            One("com.paypal.android.p2pmobile", "PayPal", "paypal://"),
        )
    }

    private val byPkg by lazy { known.associateBy { it.pkg } }

    var all by mutableStateOf<List<AppEntry>>(emptyList())
        internal set

    var byKey by mutableStateOf<Map<String, AppEntry>>(emptyMap())
        internal set

    var loaded by mutableStateOf(false)
        private set

    var iconRound by mutableIntStateOf(0)
        private set

    private fun keyOf(pkg: String) = "$pkg/app"

    /** The ones there now. The phone answers only on its own thread. */
    private suspend fun here(): List<One> =
        withContext(Dispatchers.Main) { known.filter { it.always || IPhone.canOpen(it.door) } }

    suspend fun load(context: Context) {
        val list =
            here().map { o ->
                PackageManager.known[o.pkg] = o.door
                PackageManager.labels[o.pkg] = o.name
                val key = keyOf(o.pkg)
                AppEntry(key, Phone.renamed(key) ?: o.name, o.pkg, browser = o.browser, roles = setOfNotNull(o.role))
            }
        all = list.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
        byKey = list.associateBy { it.key }
        loaded = true
    }

    suspend fun stale(context: Context): Boolean =
        loaded && here().map { keyOf(it.pkg) }.toSet() != all.map { it.key }.toSet()

    fun drop(gone: (String) -> Boolean) {
        all = all.filterNot { gone(it.key) }
        byKey = byKey.filterKeys { !gone(it) }
    }

    fun redrawIcons() {
        iconRound++
    }

    /** What sorting needs to know about each app. */
    fun facts(): List<Categories.Facts> =
        all.filter { it.key !in Phone.hidden }
            .map { Categories.Facts(it.key, it.label, it.pkg, it.declared, it.game, it.browser, it.roles) }

    /** A website's own picture. An app's is drawn by [Picture]. */
    fun icon(context: Context, key: String, px: Int): ImageBitmap? =
        if (Pins.isPin(key)) Pins.icon(context, key, px) else null

    /** Whether [Picture] draws [key]. */
    fun drawn(key: String): Boolean = key in byKey

    /** The app's own drawing for a Kue app; for another, what it is for or its first letter. */
    @Composable
    fun Picture(key: String, size: Dp, modifier: Modifier = Modifier) {
        val e = byKey[key] ?: return
        val o = byPkg[e.pkg] ?: return
        val shape = IconLook.composeShape(Phone.iconShape)
        if (o.kue != 0) {
            Image(painterResource(o.kue), contentDescription = null, modifier = modifier.size(size).clip(shape))
            return
        }
        Box(
            modifier.size(size).clip(shape).background(if (o.always) K.KueBlue.copy(alpha = 0.9f) else colour(o.pkg)),
            contentAlignment = Alignment.Center,
        ) {
            if (o.icon != null) KueSettings.Icon(o.icon, size * 0.56f, if (o.always) K.Dark else Color.White, 2f)
            else Words(o.name.take(1).uppercase(), (size.value * 0.42f).toInt(), Color.White, bold = true)
        }
    }

    /** A steady colour of its own for each app without a drawing. */
    private fun colour(pkg: String): Color = Color.hsl(((pkg.hashCode() and 0x7FFFFFFF) % 360).toFloat(), 0.42f, 0.38f)

    fun labelOf(key: String): String = byKey[key]?.label ?: Phone.renamed(key) ?: Pins.label(key) ?: ""

    /** Opens the app (or website) [key]. A locked one asks for a face, a finger or the code first. */
    fun open(context: Context, key: String, view: View? = null, from: Rect? = null) {
        val name = labelOf(key)
        val go = {
            Phone.opened(key)
            if (Pins.isPin(key)) Pins.open(context, key, from)
            else
                byKey[key]?.let { e ->
                    val door = byPkg[e.pkg]?.door.orEmpty()
                    if (door.isEmpty()) Dialler.open(context)
                    else
                        IPhone.open(door) { went ->
                            if (!went) {
                                Report.note("couldn't open " + e.pkg)
                                Ui.say("Couldn't open " + e.label)
                            }
                        }
                }
        }
        val open: () -> Unit = {
            if (key in Phone.locked) Guard.ask("Open $name") { go() } else go()
        }
        // A breath first, for the apps it was asked for.
        if (key in Between.waits(context)) Nav.sheet = Sheet.Breath(key, open) else open()
    }

    /** An app comes with the phone as far as this can tell, so taking one off is left to the iPhone. */
    fun builtIn(context: Context, entry: AppEntry): Boolean = true

    fun shortcuts(context: Context, entry: AppEntry): List<ShortcutInfo> = emptyList()

    fun shortcutIcon(context: Context, s: ShortcutInfo, px: Int): ImageBitmap? = null

    fun openShortcut(context: Context, s: ShortcutInfo) {}

    fun pinShortcut(context: Context, s: ShortcutInfo) {}

    /** The first in the list above that does it, so the phone comes before FaceTime. */
    private fun byRole(vararg role: String): AppEntry? = role.firstNotNullOfOrNull { r ->
        known.firstNotNullOfOrNull { o -> byKey[keyOf(o.pkg)]?.takeIf { r in it.roles } }
    }

    private val categories =
        mapOf(
            Intent.CATEGORY_APP_MUSIC to Categories.ROLE_MUSIC,
            Intent.CATEGORY_APP_GALLERY to Categories.ROLE_GALLERY,
            Intent.CATEGORY_APP_MESSAGING to Categories.ROLE_SMS,
            Intent.CATEGORY_APP_CONTACTS to Categories.ROLE_DIAL,
            Intent.CATEGORY_APP_EMAIL to Categories.ROLE_EMAIL,
            Intent.CATEGORY_APP_CALENDAR to Categories.ROLE_CALENDAR,
            Intent.CATEGORY_APP_MAPS to Categories.ROLE_MAPS,
            Intent.CATEGORY_APP_MARKET to Categories.ROLE_MARKET,
            "android.intent.category.APP_FILES" to Categories.ROLE_FILES,
            "android.intent.category.APP_WEATHER" to Categories.ROLE_WEATHER,
            "android.intent.category.APP_FITNESS" to Categories.ROLE_FITNESS,
        )

    /** The app that does the job [intent] asks for: a Kue app first. */
    fun forIntent(context: Context, intent: Intent): AppEntry? {
        KueFirst.forIntent(intent)?.let {
            return it
        }
        intent.categories
            ?.firstNotNullOfOrNull { categories[it] }
            ?.let { r ->
                byRole(r)?.let {
                    return it
                }
            }
        return when {
            intent.action == Intent.ACTION_DIAL || intent.data?.scheme == "tel" -> byRole(Categories.ROLE_DIAL)
            intent.data?.scheme in setOf("sms", "smsto") -> byRole(Categories.ROLE_SMS)
            intent.data?.scheme in setOf("http", "https") -> all.firstOrNull { it.browser }
            intent.data?.scheme == "mailto" -> byRole(Categories.ROLE_EMAIL)
            intent.action == MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA -> byRole(Categories.ROLE_GALLERY)
            else -> null
        }
    }
}

/** Asking for a face, a finger or the code before a locked app opens. MainActivity does the asking. */
object Guard {
    var asker: ((String, () -> Unit) -> Unit)? = null

    fun ask(title: String, then: () -> Unit) {
        val a = asker
        if (a == null) Ui.say("Unlock KuePhone to open that") else a(title, then)
    }
}

/** The Kue apps first: for a kind of app, the Kue app that does it, when it is on the phone. */
object KueFirst {
    private val BY_KIND =
        mapOf(
            Intent.CATEGORY_APP_CALENDAR to "art.kquinn.kuediary",
            Intent.CATEGORY_APP_GALLERY to "art.kquinn.kuephotos",
            Intent.CATEGORY_APP_MUSIC to "art.kquinn.kuesounds",
            "android.intent.category.APP_FITNESS" to "art.kquinn.kuehealth",
        )

    const val DIARY = "art.kquinn.kuediary"

    fun has(pkg: String): Boolean = Apps.all.any { it.pkg == pkg }

    fun forKind(category: String): AppEntry? = BY_KIND[category]?.let { p -> Apps.all.firstOrNull { it.pkg == p } }

    fun forIntent(intent: Intent): AppEntry? = intent.categories?.firstNotNullOfOrNull { forKind(it) }
}

/** Opening the diary: KueDiary when it is on the phone, at the day tapped; otherwise the iPhone's own calendar. */
object DiaryOpen {
    private fun go(context: Context, at: Long) {
        val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
        // The iPhone's calendar counts its seconds from the start of 2001.
        val door =
            if (KueFirst.has(KueFirst.DIARY)) "kuediary://?go=" + Uri.encode("day:$day")
            else "calshow:" + (at / 1000 - 978_307_200L)
        IPhone.open(door) { if (!it) Ui.say("No calendar app found") }
    }

    fun openDay(context: Context, at: Long = System.currentTimeMillis()) = go(context, at)

    fun openEvent(context: Context, id: Long, begin: Long) = go(context, begin)
}
