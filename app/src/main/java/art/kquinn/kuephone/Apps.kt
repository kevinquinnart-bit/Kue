package art.kquinn.kuephone

import android.app.ActivityOptions
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** One app that can be opened: its key, the name shown, and what Android needs to open it. */
data class AppEntry(
    val key: String,
    val label: String,
    val pkg: String,
    val component: ComponentName,
    val user: UserHandle,
    /** On the work profile or Private Space, not the person's own. */
    val otherProfile: Boolean,
    val installedAt: Long,
    /** The kind its maker declared to Android (ApplicationInfo.CATEGORY_*), -1 when none. */
    val declared: Int = -1,
    val game: Boolean = false,
    /** The phone can open web pages with it. */
    val browser: Boolean = false,
    /** What the phone says it can do (Categories.ROLE_*), for sorting it into a folder. */
    val roles: Set<String> = emptySet(),
)

/**
 * Every app on the phone that has an icon to open (v7, 18 December 2026: a website's or shortcut's own name from the person; v6, 17 December 2026: an app taken off while the list is read can't come back in it; v5, 11 December 2026: what each app can do, for sorting; v4 10 December 2026), read through Android's own launcher service
 * (LauncherApps), the work profile included. Kept fresh as apps are put on, taken off or updated.
 */
object Apps {
    var all by mutableStateOf<List<AppEntry>>(emptyList())
        private set
    var byKey by mutableStateOf<Map<String, AppEntry>>(emptyMap())
        private set
    var loaded by mutableStateOf(false)
        private set
    /** Goes up whenever icons should be drawn again (icon pack or shape changed). */
    var iconRound by mutableIntStateOf(0)
        private set

    private val icons = ConcurrentHashMap<String, ImageBitmap>()
    private val infos = ConcurrentHashMap<String, LauncherActivityInfo>()

    fun keyOf(component: ComponentName, user: UserHandle, serial: Long, own: Boolean): String =
        component.flattenToShortString() + if (own) "" else "@$serial"

    private fun launcher(context: Context) = context.getSystemService(LauncherApps::class.java)

    /** Goes up each time an app is put on, changed or taken off. */
    private var changes = 0

    /** Reads every app again, and again if one was put on or taken off meanwhile. Hops off the main thread itself. */
    suspend fun load(context: Context) {
        while (true) {
            val before = changes
            val (list, found) = read(context.applicationContext)
            if (before != changes) continue
            infos.clear()
            infos.putAll(found)
            // An updated app may have a new icon.
            icons.keys.retainAll(found.keys + Pins.keys())
            all = list
            byKey = list.associateBy { it.key }
            loaded = true
            return
        }
    }

    /** Whether the apps that can be opened differ from the ones last read (Android's word that one came or went was missed). */
    suspend fun stale(context: Context): Boolean {
        if (!loaded) return false
        val now = withContext(Dispatchers.IO) {
            val me = Process.myUserHandle()
            runCatching { launcher(context.applicationContext).getActivityList(null, me).map { keyOf(it.componentName, me, 0L, true) }.toSet() }.getOrNull()
        }
        return !now.isNullOrEmpty() && now != all.filter { !it.otherProfile }.map { it.key }.toSet()
    }

    private suspend fun read(app: Context): Pair<List<AppEntry>, Map<String, LauncherActivityInfo>> =
        withContext(Dispatchers.IO) {
            val la = launcher(app)
            val um = app.getSystemService(UserManager::class.java)
            val me = Process.myUserHandle()
            val profiles = runCatching { um.userProfiles }.getOrDefault(listOf(me))
            // The apps the phone offers for opening a web page: the browsers.
            val browsers = runCatching {
                val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
                app.packageManager.queryIntentActivities(web, PackageManager.MATCH_ALL).map { it.activityInfo.packageName }.toSet()
            }.getOrDefault(emptySet())
            val roles = roles(app)
            val found = HashMap<String, LauncherActivityInfo>()
            val list = ArrayList<AppEntry>()
            for (user in profiles) {
                val serial = um.getSerialNumberForUser(user)
                val acts = runCatching { la.getActivityList(null, user) }.getOrDefault(emptyList())
                for (a in acts) {
                    // KuePhone lists itself too (Kevin, 10 December 2026: "I can't find KuePhone app"); tapped, it opens its Settings.
                    val key = keyOf(a.componentName, user, serial, user == me)
                    found[key] = a
                    val ai = a.applicationInfo
                    @Suppress("DEPRECATION")
                    val game = ai.category == ApplicationInfo.CATEGORY_GAME || ai.flags and ApplicationInfo.FLAG_IS_GAME != 0
                    list += AppEntry(
                        key = key, label = Phone.renamed(key) ?: a.label.toString().trim(), pkg = a.componentName.packageName,
                        component = a.componentName, user = user, otherProfile = user != me, installedAt = a.firstInstallTime,
                        declared = ai.category, game = game, browser = a.componentName.packageName in browsers,
                        roles = roles[a.componentName.packageName] ?: emptySet(),
                    )
                }
            }
            list.sortWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.label })
            list to found
        }

    /** An app changed (put on, updated, taken off): its old icon goes. */
    fun forget(pkg: String) {
        changes++
        icons.keys.removeAll { it.startsWith("$pkg/") }
    }

    /** The app has gone: out of the list at once, so nothing puts it back on the home screen before it is read again. */
    fun drop(gone: (String) -> Boolean) {
        all = all.filterNot { gone(it.key) }
        byKey = byKey.filterKeys { !gone(it) }
    }

    /** Every icon is drawn again (a new icon pack or shape was chosen). */
    fun redrawIcons() {
        icons.clear()
        iconRound++
    }

    /** What sorting needs to know about each app. */
    fun facts(): List<Categories.Facts> = all.filter { it.key !in Phone.hidden }.map {
        Categories.Facts(it.key, it.label, it.pkg, it.declared, it.game, it.browser, it.roles)
    }

    /**
     * What each app can do, by package, as the phone itself reports it: which apps say they are the phone's music,
     * messages, contacts, email, calendar, maps, calculator, files, weather, fitness or app store, and which open phone
     * numbers, texts, email addresses, the camera, places, music, videos, pictures or PDFs (Kevin, 10 December 2026: the
     * sort "missed a lot"). Used only for apps that no name or package rule places.
     */
    private fun roles(context: Context): Map<String, Set<String>> {
        val pm = context.packageManager
        val out = HashMap<String, MutableSet<String>>()
        fun mark(role: String, intent: Intent) {
            runCatching { pm.queryIntentActivities(intent, PackageManager.MATCH_ALL) }.getOrDefault(emptyList())
                .forEach { out.getOrPut(it.activityInfo.packageName) { HashSet() } += role }
        }
        fun main(category: String) = Intent(Intent.ACTION_MAIN).addCategory(category)
        fun view(uri: String, type: String? = null): Intent {
            val i = Intent(Intent.ACTION_VIEW)
            if (type == null) i.setData(Uri.parse(uri)) else i.setDataAndType(Uri.parse(uri), type)
            return i
        }
        mark(Categories.ROLE_MUSIC, main(Intent.CATEGORY_APP_MUSIC))
        mark(Categories.ROLE_GALLERY, main(Intent.CATEGORY_APP_GALLERY))
        mark(Categories.ROLE_MESSAGING, main(Intent.CATEGORY_APP_MESSAGING))
        mark(Categories.ROLE_CONTACTS, main(Intent.CATEGORY_APP_CONTACTS))
        mark(Categories.ROLE_EMAIL, main(Intent.CATEGORY_APP_EMAIL))
        mark(Categories.ROLE_CALENDAR, main(Intent.CATEGORY_APP_CALENDAR))
        mark(Categories.ROLE_MAPS, main(Intent.CATEGORY_APP_MAPS))
        mark(Categories.ROLE_CALCULATOR, main(Intent.CATEGORY_APP_CALCULATOR))
        mark(Categories.ROLE_MARKET, main(Intent.CATEGORY_APP_MARKET))
        // Named in full: these three came in later Androids than KuePhone's oldest (8).
        mark(Categories.ROLE_FILES, main("android.intent.category.APP_FILES"))
        mark(Categories.ROLE_WEATHER, main("android.intent.category.APP_WEATHER"))
        mark(Categories.ROLE_FITNESS, main("android.intent.category.APP_FITNESS"))
        mark(Categories.ROLE_DIAL, Intent(Intent.ACTION_DIAL, Uri.parse("tel:123")))
        mark(Categories.ROLE_SMS, Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:123")))
        mark(Categories.ROLE_EMAIL, Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:a@example.com")))
        mark(Categories.ROLE_CAMERA, Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE))
        mark(Categories.ROLE_MAPS, view("geo:0,0?q=London"))
        mark(Categories.ROLE_AUDIO, view("content://kue/a", "audio/*"))
        mark(Categories.ROLE_VIDEO, view("content://kue/v", "video/*"))
        mark(Categories.ROLE_IMAGE, view("content://kue/i", "image/*"))
        mark(Categories.ROLE_PDF, view("content://kue/d", "application/pdf"))
        return out
    }

    /** The icon for [key] (an app, or a web shortcut), drawn at [px] across and kept. Call off the main thread. */
    fun icon(context: Context, key: String, px: Int): ImageBitmap? {
        icons[key]?.let { if (it.width >= px) return it }
        if (Pins.isPin(key)) return Pins.icon(context, key, px)?.also { icons[key] = it }
        val info = infos[key] ?: return null
        val density = context.resources.displayMetrics.densityDpi
        val own = !key.contains('@')
        val bmp = runCatching {
            // The chosen icon pack's own picture first; then the app's icon, in the chosen shape.
            val fromPack = if (own) IconLook.packIcon(context, info.componentName) else null
            when {
                fromPack != null -> fromPack.toBitmap(px, px)
                own && Phone.iconShape != 0 -> IconLook.shaped(info.getIcon(density), px, Phone.iconShape)
                else -> info.getBadgedIcon(density).toBitmap(px, px)
            }.asImageBitmap()
        }.getOrNull() ?: return null
        icons[key] = bmp
        return bmp
    }

    /** The name shown for [key]: the app's, website's or shortcut's, or the one the person gave it. */
    fun labelOf(key: String): String = byKey[key]?.label ?: Phone.renamed(key) ?: Pins.label(key) ?: ""

    /**
     * Opens the app (or web shortcut) [key]. A locked app asks for a fingerprint or the screen lock first. [view] and
     * [from] let the app grow out of its icon as it opens.
     */
    fun open(context: Context, key: String, view: View? = null, from: Rect? = null) {
        val name = labelOf(key)
        val go = {
            Phone.opened(key)
            if (byKey[key]?.pkg == context.packageName) { Nav.drawer = false; Nav.sheet = null; Nav.settings = true }
            else if (Pins.isPin(key)) Pins.open(context, key, from)
            else byKey[key]?.let { e ->
                // Reduce motion: the app opens without growing out of its icon.
                val opts = if (!Phone.reduceMotion && view != null && from != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    runCatching { ActivityOptions.makeClipRevealAnimation(view, from.left, from.top, from.width(), from.height()).toBundle() }.getOrNull()
                } else null
                runCatching { launcher(context).startMainActivity(e.component, e.user, from, opts) }
                    .onFailure {
                        Report.note("couldn't open " + e.pkg + ": " + it.message)
                        Ui.say("Couldn't open " + e.label)
                    }
            }
        }
        if (key in Phone.locked) Guard.ask("Open $name") { go() } else go()
    }

    /** The app's page in the phone's settings: permissions, storage, force stop. */
    fun details(context: Context, entry: AppEntry) {
        runCatching { launcher(context).startAppDetailsActivity(entry.component, entry.user, null, null) }
    }

    /** Asks Android to take the app off the phone. Android asks the person first. */
    fun uninstall(context: Context, entry: AppEntry) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_DELETE, Uri.fromParts("package", entry.pkg, null))
                    .putExtra(Intent.EXTRA_USER, entry.user)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure { Report.note("uninstall " + entry.pkg + ": " + it.message) }
    }

    /** Whether the app came with the phone and can't be taken off. */
    fun builtIn(context: Context, entry: AppEntry): Boolean = runCatching {
        val flags = context.packageManager.getApplicationInfo(entry.pkg, 0).flags
        flags and ApplicationInfo.FLAG_SYSTEM != 0 && flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0
    }.getOrDefault(false)

    /**
     * The app's own shortcuts (WhatsApp's chats, Chrome's new tab), shown on a hold. Android gives them only to the
     * phone's chosen home screen, so they show once KuePhone is that.
     */
    fun shortcuts(context: Context, entry: AppEntry): List<ShortcutInfo> {
        val la = launcher(context)
        if (!runCatching { la.hasShortcutHostPermission() }.getOrDefault(false)) return emptyList()
        val q = LauncherApps.ShortcutQuery()
            .setPackage(entry.pkg)
            .setActivity(entry.component)
            .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED)
        return runCatching { la.getShortcuts(q, entry.user).orEmpty() }.getOrDefault(emptyList())
            .filter { it.isEnabled }
            .sortedWith(compareBy<ShortcutInfo> { if (it.isDynamic) 0 else 1 }.thenBy { it.rank })
            .take(5)
    }

    fun shortcutIcon(context: Context, s: ShortcutInfo, px: Int): ImageBitmap? = runCatching {
        launcher(context).getShortcutIconDrawable(s, context.resources.displayMetrics.densityDpi)?.toBitmap(px, px)?.asImageBitmap()
    }.getOrNull()

    fun openShortcut(context: Context, s: ShortcutInfo) {
        runCatching { launcher(context).startShortcut(s, null, null) }
            .onFailure { Report.note("shortcut " + s.`package` + ": " + it.message); Ui.say("Couldn't open that shortcut") }
    }

    /** Puts one of an app's own shortcuts on the home screen, as its own icon. */
    fun pinShortcut(context: Context, s: ShortcutInfo) {
        val la = launcher(context)
        runCatching {
            val already = la.getShortcuts(
                LauncherApps.ShortcutQuery().setPackage(s.`package`).setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED),
                s.userHandle,
            ).orEmpty().map { it.id }
            la.pinShortcuts(s.`package`, (already + s.id).distinct(), s.userHandle)
        }.onFailure { Report.note("pin shortcut: " + it.message) }
        val key = Pins.remember(context, s)
        Store.update { it.addApp(key) }
        Ui.say((s.shortLabel ?: "Shortcut").toString() + " is on the home screen")
    }

    /**
     * The app the phone opens for [intent] (calls, texts, the web, the camera), as one on the home screen: used to
     * fill the dock the first time KuePhone opens.
     */
    fun forIntent(context: Context, intent: Intent): AppEntry? {
        val pkg = runCatching {
            context.packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
        }.getOrNull()
        val chosen = pkg?.takeIf { it != "android" }?.let { p -> all.firstOrNull { it.pkg == p && !it.otherProfile } }
        if (chosen != null) return chosen
        // No single choice (Android would ask): the first app that can do it.
        val any = runCatching { context.packageManager.queryIntentActivities(intent, 0).map { it.activityInfo.packageName } }.getOrDefault(emptyList())
        return any.firstNotNullOfOrNull { p -> all.firstOrNull { it.pkg == p && !it.otherProfile } }
    }
}

/** Asking for a fingerprint or the screen lock before a locked app opens. MainActivity does the asking. */
object Guard {
    var asker: ((String, () -> Unit) -> Unit)? = null

    fun ask(title: String, then: () -> Unit) {
        val a = asker
        if (a == null) Ui.say("Unlock KuePhone to open that") else a(title, then)
    }
}
