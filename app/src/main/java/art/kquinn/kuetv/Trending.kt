// v2026.12.31
package art.kquinn.kuetv

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.text.Normalizer
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

/**
 * What is new on the big streaming services and the UK's own TV apps, for the banner across the top of Home: from each,
 * the best known of the series that have had new episodes in the last ten days, with a wide picture and a line about it. From
 * TVmaze ([Maze]). Kept on the device for twelve hours, so the banner shows straight away when KueTV opens.
 */
object Trending {
    /**
     * A service: its name, TVmaze's names for it and the channels whose programmes are in it, and how its app on the TV
     * is recognised.
     */
    class Service(
        val name: String,
        val channels: List<String>,
        val names: List<String>,
        val packages: List<String> = emptyList(),
    )

    val services =
        listOf(
            Service("Netflix", listOf("Netflix"), listOf("netflix"), listOf("netflix")),
            Service("Prime Video", listOf("Prime Video"), listOf("prime video"), listOf("com.amazon.avod", "primevideo")),
            Service(
                "BBC iPlayer",
                listOf("BBC iPlayer", "BBC One", "BBC Two", "BBC Three", "BBC Four"),
                listOf("iplayer"),
                listOf("iplayer"),
            ),
            Service("Disney+", listOf("Disney+"), listOf("disney"), listOf("disney")),
            Service(
                "ITVX",
                listOf("ITVX", "ITV1", "ITV2", "ITV3", "ITV4", "ITVBe"),
                listOf("itvx", "itv hub"),
                listOf("com.itv.", "air.itv"),
            ),
            Service("Apple TV", listOf("Apple TV", "Apple TV+"), listOf("apple tv"), listOf("com.apple.atve")),
            Service(
                "Channel 4",
                listOf("Channel 4", "E4", "More4", "Film4"),
                listOf("channel 4", "all 4"),
                listOf("channel4"),
            ),
            Service("Paramount+", listOf("Paramount+"), listOf("paramount"), listOf("com.cbs.")),
            Service(
                "5",
                listOf("5", "5STAR", "5USA", "5ACTION", "5SELECT"),
                listOf("my5", "channel 5"),
                listOf("channel5", "my5", "demand5"),
            ),
            Service("HBO Max", listOf("HBO Max", "Max"), listOf("hbo max"), listOf("com.wbd.", "com.hbo.")),
        )

    /** One slide: a series with something new ([what]: "New series", "New season", "New episodes") on a service. */
    data class Slide(
        val service: String,
        val title: String,
        val what: String,
        val about: String,
        val picture: String,
        val poster: String,
        val link: String = "",
    )

    /** The slides, a service at a time in turn; empty until they have been fetched. */
    var slides by mutableStateOf<List<Slide>>(emptyList())
        private set

    /** For the automatic checks only. */
    internal fun setForChecks(list: List<Slide>) {
        slides = list
    }

    private const val KEEP_MS = 12 * 60 * 60_000L
    private const val DAYS = 10
    private const val PER_SERVICE = 4

    private fun file(context: Context) = File(context.filesDir, "newontv.json")

    /** The kept slides at once, then fresh ones from the internet if the kept ones are more than half a day old. */
    suspend fun load(context: Context) {
        val f = file(context)
        val kept = withContext(Dispatchers.IO) { runCatching { parseKept(f.readText()) }.getOrNull() }
        if (kept != null && kept.slides.isNotEmpty()) slides = kept.slides
        if (kept != null && System.currentTimeMillis() - kept.at < KEEP_MS && kept.slides.isNotEmpty()) return
        val pictures = HashMap(kept?.pictures.orEmpty())
        val found =
            withContext(Dispatchers.IO) {
                // The list the banner was made from before is not used again.
                File(context.filesDir, "trending2.json").delete()
                runCatching { lately(LocalDate.now()) }
                    .onFailure { Report.note("New on TV", "couldn't ask TVmaze: " + it.message) }
                    .getOrDefault(emptyMap())
            }
        if (found.isEmpty()) return
        // A picture for each, a service at a time in turn, so the first ones are there soon the first time.
        val each = services.associate { it.name to ArrayList<Slide>() }
        val waiting = services.associate { it.name to ArrayDeque(found[it.name].orEmpty()) }
        repeat(PER_SERVICE) {
            for (s in services) {
                val next =
                    withContext(Dispatchers.IO) { runCatching { pictured(waiting.getValue(s.name), pictures) } }
                        .getOrNull() ?: continue
                each.getValue(s.name) += next
            }
            if (kept == null || kept.slides.isEmpty()) slides = inTurn(services.map { each.getValue(it.name) })
        }
        val fresh = inTurn(services.map { each.getValue(it.name) })
        if (fresh.isEmpty()) return
        slides = fresh
        Report.note("New on TV", services.joinToString { it.name + " " + each.getValue(it.name).size })
        val known = found.values.flatten().map { it.id }.toSet()
        withContext(Dispatchers.IO) {
            runCatching { f.writeText(keep(Kept(System.currentTimeMillis(), fresh, pictures.filterKeys { it in known }))) }
        }
    }

    /** The next of [waiting] that has a wide picture, as a slide; the banner is built round the picture. */
    private fun pictured(waiting: ArrayDeque<New>, pictures: MutableMap<Int, String>): Slide? {
        while (true) {
            val n = waiting.removeFirstOrNull() ?: return null
            val picture = pictures.getOrPut(n.id) { Maze.widePicture(n.id) }
            if (picture.isNotBlank()) return Slide(n.service, n.title, n.what, n.about, picture, n.poster, n.link)
        }
    }

    /** The first of each service, then the second of each, and so on. */
    internal fun inTurn(each: List<List<Slide>>): List<Slide> =
        (0 until (each.maxOfOrNull { it.size } ?: 0)).flatMap { i -> each.mapNotNull { it.getOrNull(i) } }

    /** A series with new episodes on a service; the higher its [score], the sooner it is shown. */
    internal class New(
        val id: Int,
        val service: String,
        val title: String,
        val what: String,
        val about: String,
        val poster: String,
        val link: String,
        val score: Int,
    )

    private fun lately(today: LocalDate): Map<String, List<New>> =
        pick((0 until DAYS).flatMap { Maze.shownOn(today.minusDays(it.toLong()).toString()) }, today)

    /**
     * From TVmaze's lists of what was first shown each day: each service's series, the best known first (TVmaze's own
     * weight for each, 0 to 100). A new series or season goes up, one shown days ago or not in English down a little,
     * and sport further; the news is left out.
     */
    internal fun pick(days: List<String>, today: LocalDate): Map<String, List<New>> {
        class Seen(val show: JsonObject, val service: String) {
            val parts = HashSet<Pair<Int, Int>>()
            var last = ""
        }
        val seen = LinkedHashMap<Int, Seen>()
        with(Maze) {
            for (e in days.flatMap { array(it) }) {
                val o = e.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val show = o.part("show") ?: o.part("_embedded")?.part("show") ?: continue
                val id = show.words("id").toIntOrNull() ?: continue
                if (show.words("type") == "News") continue
                val channel = (show.part("webChannel") ?: show.part("network"))?.words("name").orEmpty()
                val service = services.firstOrNull { channel in it.channels }?.name ?: continue
                val s = seen.getOrPut(id) { Seen(show, service) }
                s.parts += (o.words("season").toIntOrNull() ?: 0) to (o.words("number").toIntOrNull() ?: 0)
                s.last = maxOf(s.last, o.words("airdate"))
            }
            return seen
                .map { (id, s) ->
                    val what = whatIsNew(s.parts)
                    val old = runCatching { ChronoUnit.DAYS.between(LocalDate.parse(s.last), today).toInt() }
                    val score =
                        (s.show.words("weight").toIntOrNull() ?: 0) +
                            (when (what) {
                                "New series" -> 8
                                "New season" -> 5
                                else -> 0
                            }) - (if (s.show.words("language") == "English") 0 else 10) -
                            (if (s.show.words("type") == "Sports") 25 else 0) - old.getOrDefault(DAYS)
                    New(
                        id,
                        s.service,
                        s.show.words("name"),
                        what,
                        LocalPlayers.plainWords(s.show.words("summary")),
                        s.show.part("image")?.words("original").orEmpty(),
                        s.show.words("officialSite").takeIf { it.startsWith("https://") }.orEmpty(),
                        score,
                    )
                }
                .sortedByDescending { it.score }
                .groupBy { it.service }
        }
    }

    /**
     * What is new about a series, from the (season, number) of what was shown. Some programmes count their seasons by
     * the year, and start another each January: that is not a new season to anyone.
     */
    internal fun whatIsNew(parts: Set<Pair<Int, Int>>): String =
        when {
            (1 to 1) in parts -> "New series"
            parts.any { (season, number) -> number == 1 && season in 2..999 } -> "New season"
            parts.size == 1 -> "New episode"
            else -> "New episodes"
        }

    internal class Kept(val at: Long, val slides: List<Slide>, val pictures: Map<Int, String>)

    internal fun keep(k: Kept): String =
        JSONObject()
            .put("at", k.at)
            .put("pictures", JSONObject().apply { k.pictures.forEach { (id, url) -> put(id.toString(), url) } })
            .put(
                "slides",
                JSONArray().apply {
                    k.slides.forEach { s ->
                        put(
                            JSONObject()
                                .put("service", s.service)
                                .put("title", s.title)
                                .put("what", s.what)
                                .put("about", s.about)
                                .put("picture", s.picture)
                                .put("poster", s.poster)
                                .put("link", s.link)
                        )
                    }
                },
            )
            .toString()

    internal fun parseKept(text: String): Kept {
        val o = JSONObject(text)
        val a = o.getJSONArray("slides")
        val p = o.getJSONObject("pictures")
        return Kept(
            o.getLong("at"),
            (0 until a.length()).map { i ->
                val s = a.getJSONObject(i)
                Slide(
                    s.getString("service"),
                    s.getString("title"),
                    s.getString("what"),
                    s.optString("about"),
                    s.getString("picture"),
                    s.optString("poster"),
                    s.optString("link"),
                )
            },
            p.keys().asSequence().associate { it.toInt() to p.getString(it) },
        )
    }

    /**
     * Opens the series in the service's app on this TV, or just the app where it won't take the link; if it isn't on
     * the TV, the app store on a search for it.
     */
    fun open(context: Context, slide: Slide) {
        val service = services.firstOrNull { it.name == slide.service } ?: return
        val pkg =
            DeviceApps.list(context)
                .firstOrNull { a ->
                    val n = a.name.lowercase()
                    n == service.name.lowercase() ||
                        service.names.any { n.contains(it) } ||
                        service.packages.any { a.packageName.lowercase().contains(it) }
                }
                ?.packageName
        if (pkg != null && slide.link.isNotBlank() && CatchUpApps.open(context, slide.link to pkg)) {
            Report.note("New on TV", slide.service + ": opened on " + slide.title)
            return
        }
        if (pkg == null || !TvAppsOnDevice.open(context, pkg)) TvAppsOnDevice.openStore(context, service.name)
    }
}

/** Every app on this device that can be opened, for the row of apps on Home. */
object DeviceApps {
    class App(val packageName: String, val name: String, val picture: Bitmap?)

    /** [square]: each app's square icon, for a list, rather than a TV app's wide banner. */
    fun list(context: Context, square: Boolean = false): List<App> {
        val pm = context.packageManager
        val found = LinkedHashMap<String, App>()
        for (category in listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER)) {
            val list = runCatching {
                pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(category), 0)
            }
                .getOrDefault(emptyList())
            for (info in list) {
                val a = info.activityInfo ?: continue
                if (a.packageName == context.packageName || a.packageName in found) continue
                val name = runCatching { info.loadLabel(pm).toString() }.getOrDefault(a.packageName)
                // A TV app's wide banner where it has one, otherwise its icon.
                val picture = runCatching {
                    val d =
                        if (square) info.loadIcon(pm)
                        else a.loadBanner(pm) ?: a.applicationInfo.loadBanner(pm) ?: info.loadIcon(pm)
                    val wide = !square && d.intrinsicWidth > d.intrinsicHeight
                    val w = if (wide) 320 else 120
                    val h = if (wide) 180 else 120
                    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { b ->
                        d.setBounds(0, 0, w, h)
                        d.draw(Canvas(b))
                    }
                }
                    .getOrNull()
                found[a.packageName] = App(a.packageName, name, picture)
            }
        }
        return found.values.sortedBy { it.name.lowercase() }
    }

    /** The apps whose name has [typed] in it, those starting with it first; all of them when nothing is typed. */
    fun matching(apps: List<App>, typed: String): List<App> {
        val t = typed.trim().lowercase()
        return if (t.isEmpty()) apps
        else apps.filter { it.name.lowercase().contains(t) }.sortedBy { !it.name.lowercase().startsWith(t) }
    }
}

/**
 * KueTV as the TV's Home button. It is on while KueTV's Home button watcher ([HomeGuard]) is switched on in the TV's
 * accessibility settings, which is done from a computer: Fire OS won't let anything replace Amazon's home screen.
 */
object Launcher {
    /**
     * One part of the device's own settings that opens on its own screen, so Back comes straight back to KueTV. [tries]
     * are the ways to open it, first that this device really has wins: an action, and where a maker's screen is known,
     * that exact screen. [icon] is one of KueTV's drawn pictures ([TvSettingIcons]).
     */
    class TvSetting(val label: String, val icon: String, val below: String, val tries: List<Pair<String, String?>>)

    private fun way(action: String, screen: String? = null) = action to screen

    /**
     * The settings any Android TV or phone has, by Android's own names, with the maker's own page first where one is
     * known. A part shows only when this device opens it for any app, so each device shows what it really has: on a
     * Fire TV Network, Device and software, Apps, Remotes and Bluetooth, TV and soundbar control, Notifications and
     * Screensaver open; Display, Sound, Accessibility, Language and Date are refused to any app there, so they don't
     * show and the TV's own settings menu has them.
     */
    private val parts =
        listOf(
            TvSetting(
                "Network",
                TvSettingIcons.WIFI,
                "Wi-Fi and the connection",
                listOf(way(Settings.ACTION_WIFI_SETTINGS)),
            ),
            TvSetting(
                "Display",
                TvSettingIcons.DISPLAY,
                "Picture, resolution, screen size",
                listOf(way(Settings.ACTION_DISPLAY_SETTINGS)),
            ),
            TvSetting(
                "Sound",
                TvSettingIcons.SOUND,
                "Sound output, surround, volume",
                listOf(way(Settings.ACTION_SOUND_SETTINGS)),
            ),
            TvSetting(
                "Apps",
                KueSettings.Icons.KUE,
                "Installed apps, their storage and permissions",
                listOf(way(Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS)),
            ),
            TvSetting(
                "Remotes and Bluetooth",
                TvSettingIcons.REMOTE,
                "Remotes, headphones, game controllers",
                listOf(
                    way(
                        "com.amazon.device.settings.action.CONTROLLERS",
                        "com.amazon.tv.settings.v2/com.amazon.tv.settings.v2.tv.controllers_bluetooth_devices.ControllersAndBluetoothActivity",
                    ),
                    way(Settings.ACTION_BLUETOOTH_SETTINGS),
                ),
            ),
            TvSetting(
                "TV and soundbar control",
                TvSettingIcons.EQUIPMENT,
                "The remote working your TV, soundbar and set-top box",
                listOf(
                    way(
                        "com.amazon.tv.oobe.settings.ACTION.DEVICE_CONTROL",
                        "com.amazon.tv.devicecontrolsettings/com.amazon.tv.devicecontrolsettings.screens.main_menu.OzOobeSettingsActivity",
                    )
                ),
            ),
            TvSetting(
                "Notifications",
                KueSettings.Icons.NOTICES,
                "Which apps may show notices",
                listOf(
                    way(
                        "com.amazon.device.settings.action.NOTIFICATION_SETTING",
                        "com.amazon.tv.notificationcenter/com.amazon.tv.notificationcenter.settings.NotificationSettingsActivity",
                    ),
                    way("android.settings.ALL_APPS_NOTIFICATION_SETTINGS"),
                ),
            ),
            TvSetting(
                "Screensaver",
                TvSettingIcons.SCREENSAVER,
                "Pictures and when the screensaver starts",
                listOf(
                    way(
                        "com.amazon.device.settings.action.SCREENSAVERS",
                        "com.amazon.ftv.screensaver/com.amazon.ftv.screensaver.app.settings.ScreensaverActivity",
                    ),
                    way(Settings.ACTION_DREAM_SETTINGS),
                ),
            ),
            TvSetting(
                "Accessibility",
                TvSettingIcons.ACCESS,
                "Subtitles, screen reader, text size",
                listOf(way(Settings.ACTION_ACCESSIBILITY_SETTINGS)),
            ),
            TvSetting(
                "Language",
                KueSettings.Icons.WEB,
                "The device's language",
                listOf(way(Settings.ACTION_LOCALE_SETTINGS)),
            ),
            TvSetting(
                "Date and time",
                TvSettingIcons.CLOCK,
                "Time zone and clock",
                listOf(way(Settings.ACTION_DATE_SETTINGS)),
            ),
            TvSetting(
                "Storage",
                TvSettingIcons.STORAGE,
                "Space used and free",
                listOf(way(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)),
            ),
            TvSetting(
                "Device and software",
                KueSettings.Icons.INFO,
                "About, software updates, restart",
                listOf(
                    way(
                        "com.amazon.device.settings.action.DEVICE",
                        "com.amazon.tv.settings.v2/com.amazon.tv.settings.v2.tv.device.DeviceActivity",
                    ),
                    way(Settings.ACTION_DEVICE_INFO_SETTINGS),
                ),
            ),
            TvSetting(
                "Developer options",
                KueSettings.Icons.FIX,
                "For installing and testing apps",
                listOf(way(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)),
            ),
        )

    /**
     * The parts this device really has, each opening a real settings screen that any app may open: not the home screen,
     * not a stand-in, not one that needs the maker's own permission. A screen two parts lead to shows once.
     */
    fun tvSettings(context: Context): List<TvSetting> {
        val seen = HashSet<String>()
        return parts.filter { part ->
            target(context, part)?.let { seen.add(it.second.packageName + "/" + it.second.name) } == true
        }
    }

    /** The way a part opens on this device, and the screen it opens. */
    private fun target(context: Context, part: TvSetting): Pair<String, ActivityInfo>? {
        val pm = context.packageManager
        for ((action, screen) in part.tries) {
            val a =
                if (screen != null) {
                    val c = ComponentName.unflattenFromString(screen) ?: continue
                    runCatching { pm.getActivityInfo(c, 0) }.getOrNull()
                } else target(context, action)
            if (a != null && a.exported && a.permission.isNullOrEmpty()) return action to a
        }
        return null
    }

    private fun target(context: Context, action: String): ActivityInfo? {
        val a =
            runCatching { context.packageManager.resolveActivity(Intent(action), 0)?.activityInfo }.getOrNull()
                ?: return null
        if (
            a.packageName == HomeGuard.AMAZON_HOME ||
                a.name.contains("Dummy", ignoreCase = true) ||
                a.packageName == "android"
        )
            return null
        return a
    }

    /** Opens one part of the TV's settings inside KueTV's own task, so Back returns to KueTV. */
    fun open(context: Context, setting: TvSetting): Boolean {
        val (action, a) = target(context, setting) ?: return false
        val intent = Intent(action).setClassName(a.packageName, a.name)
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return runCatching { context.startActivity(intent) }.isSuccess
    }

    fun isHome(context: Context): Boolean = runCatching {
        val on = Settings.Secure.getString(context.contentResolver, "enabled_accessibility_services").orEmpty()
        on.split(':').any {
            it.equals(context.packageName + "/" + HomeGuard::class.java.name, ignoreCase = true) ||
                it.equals(context.packageName + "/.HomeGuard", ignoreCase = true)
        }
    }
        .getOrDefault(false)

    /**
     * The TV's own settings. On Fire TV they live inside Amazon's home screen, so the Home button watcher leaves
     * Amazon's home screen alone while they are open. Developer options are their own screen.
     */
    fun openTvSettings(context: Context, developer: Boolean = false): Boolean {
        val tries =
            if (developer)
                listOf(
                    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS).setPackage("com.amazon.tv.settings.v2"),
                    Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
                )
            else listOf(Intent(Settings.ACTION_SETTINGS))
        if (!developer) HomeGuard.pause()
        for (intent in tries) {
            if (runCatching { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess)
                return true
        }
        HomeGuard.pausedUntil = 0
        Report.note("Home", "TV settings: nothing on this TV opened")
        return false
    }

    /** Fire TV's own tools (Quick Settings, Screen Saver), as the TV lists them. */
    fun tvTools(context: Context): List<DeviceApps.App> = DeviceApps.list(context).filter { AppKinds.isTool(it) }

    /**
     * Opens one of Fire TV's own tools by its name. They open through Amazon's home screen, which the Home button
     * watcher would close straight away, so it is left alone while they open.
     */
    fun openTvTool(context: Context, name: String): Boolean {
        val app = tvTools(context).firstOrNull { it.name.lowercase().contains(name) } ?: return false
        return openLeavingHome(context, app.packageName)
    }

    /** Opens an app with Amazon's home screen left alone for a moment, for Amazon's own apps that pass through it. */
    fun openLeavingHome(context: Context, pkg: String): Boolean {
        HomeGuard.pause()
        val ok = TvAppsOnDevice.open(context, pkg)
        if (!ok) HomeGuard.pausedUntil = 0
        return ok
    }

    /** Amazon's Appstore app. */
    const val AMAZON_STORE = "com.amazon.venezia"

    /**
     * The device's app store, on its front page: on a Fire TV the Appstore's own Featured page; elsewhere Google Play,
     * or whatever store the device has.
     */
    fun openAppstore(context: Context): Boolean {
        HomeGuard.pause()
        val pm = context.packageManager
        val tries = buildList {
            if (TvAppsOnDevice.amazon())
                add(
                    Intent("com.amazon.venezia.ade.FEATURED_LAUNCH")
                        .setClassName(AMAZON_STORE, "com.amazon.venezia.ade.ADEHomeActivity")
                )
            pm.getLeanbackLaunchIntentForPackage("com.android.vending")?.let { add(it) }
            pm.getLaunchIntentForPackage("com.android.vending")?.let { add(it) }
            add(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=")))
        }
        val ok = tries.any {
            runCatching { context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        }
        if (!ok) HomeGuard.pausedUntil = 0
        return ok
    }
}

/**
 * Live channels that open straight into their own app's live player, as Freely does. Each link was tried on a Fire TV
 * and went straight to that channel playing live.
 */
object LiveInApps {
    class Ch(val name: String, val app: String, val pkg: String, val link: String)

    val all =
        listOf(
            Ch("ITV1", "ITVX", "air.ITVMobilePlayer", "https://www.itv.com/watch?channel=itv"),
            Ch("ITV2", "ITVX", "air.ITVMobilePlayer", "https://www.itv.com/watch?channel=itv2"),
            Ch("ITV3", "ITVX", "air.ITVMobilePlayer", "https://www.itv.com/watch?channel=itv3"),
            Ch("ITV4", "ITVX", "air.ITVMobilePlayer", "https://www.itv.com/watch?channel=itv4"),
            Ch("ITV Quiz", "ITVX", "air.ITVMobilePlayer", "https://www.itv.com/watch?channel=itvbe"),
            Ch("Channel 4", "Channel 4", "com.channel4.ondemand", "channel4://www.channel4.com/now/C4"),
            Ch("4seven", "Channel 4", "com.channel4.ondemand", "channel4://www.channel4.com/now/4S"),
            // E4 opened Channel 4's live player; More4 and Film4 opened it saying "off air" at 4am, which it only says
            // for a real channel.
            Ch("E4", "Channel 4", "com.channel4.ondemand", "channel4://www.channel4.com/now/E4"),
            Ch("More4", "Channel 4", "com.channel4.ondemand", "channel4://www.channel4.com/now/M4"),
            Ch("Film4", "Channel 4", "com.channel4.ondemand", "channel4://www.channel4.com/now/F4"),
            // RTÉ Player's own Live page: its "Live Now" row of RTÉ One, RTÉ2, RTÉ News and RTÉ ISL. This is the only
            // link RTÉ Player answers for live TV; links naming one channel open its Box Sets page instead. Shown
            // everywhere: RTÉ lets some programmes play in the UK, and its app says on screen when one can't.
            Ch(
                "RTÉ Live",
                "RTÉ Player",
                "com.twentyfouri.tvbridge.rte",
                "https://www.rte.ie/rpng-static/ctv/androidTv/onnow",
            ),
        )

    // Made once, not each time a channel is looked up (it is looked up while the player's buttons are drawn).
    private val marks = Regex("\\p{Mn}+")
    private val tag = Regex("^[a-z]{2,3}\\s*[:|]\\s*")
    private val versionWords = Regex("\\(.*?\\)|\\[.*?\\]|\\b(hd|fhd|uhd|4k|sd|uk|london|raw|backup)\\b")
    private val notName = Regex("[^a-z0-9+]")
    private val known = ConcurrentHashMap<String, Optional<Ch>>()

    /**
     * The entry for a channel by its name in a provider's list ("ITV 1 HD", "UK: Channel 4", "E4 +1" is left out: the
     * apps only play the main channel). RTÉ's channels all open RTÉ Player's Live page, where the channel is picked.
     */
    fun forChannel(name: String): Ch? = known.getOrPut(name) { Optional.ofNullable(look(name)) }.orElse(null)

    private fun look(name: String): Ch? {
        val n =
            Normalizer.normalize(name, Normalizer.Form.NFD)
                .replace(marks, "")
                .lowercase()
                .replace(tag, "")
                .replace(versionWords, " ")
                .replace(notName, "")
        if (n.contains("+1") || n.contains("plus1")) return null
        val key =
            when (n) {
                "rteone",
                "rte1",
                "rteonehd",
                "rte2",
                "rtetwo",
                "rtenews",
                "rtenewsnow",
                "rtenewschannel",
                "rtejr",
                "rtejunior" -> "RTÉ Live"
                // UTV is ITV1 in Northern Ireland: ITVX plays the viewer's own region of ITV1.
                "itv",
                "itv1",
                "utv" -> "ITV1"
                "itv2" -> "ITV2"
                "itv3" -> "ITV3"
                "itv4" -> "ITV4"
                "itvquiz",
                "itvbe" -> "ITV Quiz"
                "channel4",
                "c4",
                "ch4" -> "Channel 4"
                "4seven" -> "4seven"
                "e4" -> "E4"
                "more4" -> "More4"
                "film4" -> "Film4"
                else -> return null
            }
        return all.firstOrNull { it.name == key }
    }

    /** Opens the channel in its app; if the app isn't on the TV, the app store on a search for it. */
    fun open(context: Context, ch: Ch) {
        val ok = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(ch.link))
                    .setPackage(ch.pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
            .isSuccess
        if (!ok) TvAppsOnDevice.openStore(context, ch.app)
    }
}

/**
 * Catch-up in the channel's own app, with each show's picture. Tried on the TV:
 * - ITVX: https://www.itv.com/watch/<name>/<programme id> opens the show and plays its latest episode (Coronation
 *   Street). The id comes from ITV's own search. Older episodes can't be picked by a link.
 * - Channel 4: channel4://www.channel4.com/programmes/<name> opens the show's page with Play and its episodes
 *   (Hollyoaks). The same address starting https:// isn't taken by the app.
 * - RTÉ Player: the series page, from RTÉ's own feeds.
 * - iPlayer and Virgin Media Play take no links; 5, U and TG4 open on their home page (tried before).
 */
object CatchUpApps {
    private val marks = Regex("\\p{Mn}+")
    private val tag = Regex("^[a-z]{2,3}\\s*[:|]\\s*")
    private val versionWords = Regex("\\(.*?\\)|\\[.*?\\]|\\b(hd|fhd|uhd|4k|sd|uk|london|ni|raw|backup)\\b")
    private val betweenWords = Regex("[^a-z0-9]+")
    private val notInKey = Regex("[^a-z0-9+]")
    private val http by lazy { Provider.http.newBuilder().callTimeout(15, TimeUnit.SECONDS).build() }

    internal fun plain(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFD).replace(marks, "").lowercase().replace("&", "and").filter {
            it in 'a'..'z' || it in '0'..'9'
        }

    /** A title as the shows' web addresses write it: "The Chase: Celebrity" is "the-chase-celebrity". */
    internal fun slug(title: String): String =
        Normalizer.normalize(title, Normalizer.Form.NFD)
            .replace(marks, "")
            .lowercase()
            .replace("&", "and")
            .replace("'", "")
            .replace(betweenWords, "-")
            .trim('-')

    private fun channelKey(name: String): String =
        Normalizer.normalize(name, Normalizer.Form.NFD)
            .replace(marks, "")
            .lowercase()
            .replace(tag, "")
            .replace(versionWords, " ")
            .replace("&", "")
            .replace(notInKey, "")

    /**
     * The app a channel's past programmes are in, by its name in [TvAppList]. Null for +1 channels and channels with no
     * app.
     */
    fun appFor(channelName: String): TvAppList.TvApp? {
        val n = channelKey(channelName)
        if (n.contains("+1") || n.contains("plus1")) return null
        val title =
            when (n) {
                "bbcone",
                "bbc1",
                "bbctwo",
                "bbc2",
                "bbcthree",
                "bbc3",
                "bbcfour",
                "bbc4",
                "bbcnews",
                "bbcscotland",
                "bbcalba",
                "cbbc",
                "cbeebies",
                "bbcparliament" -> "BBC iPlayer"
                "itv",
                "itv1",
                "utv",
                "itv2",
                "itv3",
                "itv4",
                "itvquiz",
                "itvbe",
                "stv" -> if (n == "stv") "STV Player" else "ITVX"
                "channel4",
                "c4",
                "ch4",
                "4seven",
                "e4",
                "more4",
                "film4" -> "Channel 4"
                "channel5",
                "5",
                "5star",
                "5usa",
                "5action",
                "5select",
                "5drama" -> "5 (Channel 5)"
                "rteone",
                "rte1",
                "rteonehd",
                "rte2",
                "rtetwo",
                "rtenews",
                "rtenewsnow",
                "rtejr",
                "rtejunior" -> "RTÉ Player"
                "virginmediaone",
                "virginmedia1",
                "virginone",
                "virginmediatwo",
                "virginmedia2",
                "virginmediathree",
                "virginmedia3",
                "virginmediamore" -> "Virgin Media Play"
                "tg4" -> "TG4 Player"
                "dave",
                "udave",
                "yesterday",
                "uyesterday",
                "alibi",
                "ualibi",
                "eden",
                "ueden",
                "gold",
                "ugold",
                "w",
                "uw",
                "drama",
                "udrama" -> "U (UKTV)"
                "s4c" -> "S4C Clic"
                "skynews" -> "Sky News"
                "gbnews" -> "GB News"
                "greattv",
                "greatmovies",
                "greataction",
                "greatmystery",
                "greatromance",
                "greatchristmas" -> "Great! Player"
                // Other countries' main channels, each to its own player.
                "nbc",
                "wnbc",
                "knbc" -> "NBC"
                "cbs",
                "wcbs",
                "kcbs" -> "Paramount+"
                "abc",
                "wabc",
                "kabc",
                "abcusa" -> "ABC (USA)"
                "fox",
                "wnyw",
                "kttv",
                "foxusa" -> "FOX"
                "pbs" -> "PBS"
                "cw",
                "thecw" -> "The CW"
                "cbsnews" -> "CBS News"
                "nbcnewsnow" -> "NBC News NOW"
                "espn",
                "espn2" -> "ESPN"
                "cbc",
                "cbctv" -> "CBC Gem"
                "ctv",
                "ctv2" -> "CTV"
                "global",
                "globaltv" -> "Global TV"
                "icitele",
                "iciradiocanadatele" -> "ICI Tou.tv"
                "abcau",
                "abctv",
                "abcaustralia",
                "abckids",
                "abcfamily",
                "abcentertains",
                "abcme",
                "abcnewsau" -> "ABC iview"
                "sbs",
                "sbsviceland",
                "sbsworldmovies",
                "sbsfood" -> "SBS On Demand"
                "seven",
                "7two",
                "7mate",
                "7flix",
                "channel7" -> "7plus"
                "nine",
                "9gem",
                "9go",
                "9life",
                "9rush",
                "channel9" -> "9Now"
                "ten",
                "10",
                "10bold",
                "10peach",
                "channel10",
                "network10" -> "10 Play"
                "tvnz1",
                "tvnz2",
                "tvnzduke",
                "duke" -> "TVNZ+"
                "three",
                "threenz",
                "bravonz" -> "ThreeNow"
                "whakaatamaori",
                "maoritelevision",
                "tereo" -> "Whakaata Māori"
                "daserste",
                "ard",
                "one",
                "tagesschau24",
                "ardalpha" -> "ARD Mediathek"
                "zdf",
                "zdfneo",
                "zdfinfo",
                "3sat" -> "ZDF"
                "prosieben",
                "sat1",
                "kabeleins",
                "sixx" -> "Joyn"
                "rtl",
                "vox",
                "rtlzwei",
                "ntv",
                "superrtl" -> "RTL+"
                "france2",
                "france3",
                "france4",
                "france5",
                "franceinfo" -> "france.tv"
                "tf1",
                "tmc",
                "tfx",
                "lci" -> "TF1+"
                "m6",
                "w9",
                "6ter",
                "gulli" -> "M6+"
                "arte" -> "Arte"
                "rai1",
                "rai2",
                "rai3",
                "rainews24",
                "raistoria",
                "raimovie",
                "raipremium" -> "RaiPlay"
                "canale5",
                "italia1",
                "rete4",
                "iris",
                "la5",
                "twentymediaset",
                "20mediaset" -> "Mediaset Infinity"
                "la7",
                "la7d" -> "La7"
                "la1",
                "la2",
                "tve",
                "24h",
                "clan",
                "teledeporte" -> "RTVE Play"
                "antena3",
                "lasexta",
                "neox",
                "nova",
                "mega",
                "atreseries" -> "Atresplayer"
                "telecinco",
                "cuatro",
                "fdf",
                "divinity",
                "energy",
                "bemad" -> "Mitele"
                "npo1",
                "npo2",
                "npo3" -> "NPO Start"
                "svt1",
                "svt2",
                "svtbarn",
                "kunskapskanalen" -> "SVT Play"
                "nrk1",
                "nrk2",
                "nrk3",
                "nrksuper" -> "NRK TV"
                "dr1",
                "dr2",
                "drramasjang" -> "DRTV"
                "yletv1",
                "yletv2",
                "ylefem",
                "yleteema" -> "Yle Areena"
                else -> return null
            }
        return TvAppList.all.firstOrNull { it.title == title }
    }

    /** One show as ITVX knows it: its id for links, and its picture. */
    class ItvShow(val id: String, val title: String, val picture: String)

    private val itv = ConcurrentHashMap<String, Optional<ItvShow>>()

    /** Reads ITV's search answer: the show whose name matches [title]. */
    internal fun itvFrom(json: String, title: String): ItvShow? {
        val want = plain(title)
        val results = JSONObject(json).optJSONArray("results") ?: return null
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            if (r.optString("entityType") != "programme") continue
            val d = r.optJSONObject("data") ?: continue
            val name = d.optString("programmeTitle")
            if (plain(name) != want) continue
            val id = d.optString("programmeCCId").ifBlank { continue }
            val picture =
                d.optJSONObject("latestAvailableEpisode")
                    ?.optString("imageHref")
                    .orEmpty()
                    .replace("{width}", "640")
                    .replace("{height}", "360")
                    .replace("{quality}", "80")
                    .replace("{blur}", "0")
                    .replace("{bg}", "false")
            return ItvShow(id, name, picture)
        }
        return null
    }

    /**
     * ITVX's show for a title, asked of ITV's own search once. No answer, as with no internet, isn't kept: the next
     * time asks again. Call off the screen's thread.
     */
    fun itvShow(title: String): ItvShow? {
        itv[plain(title)]?.let {
            return it.orElse(null)
        }
        val q = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
        val url =
            "https://textsearch.prd.oasvc.itv.com/search?broadcaster=itv&featureSet=clearkey,outband-webvtt,hls,aes,playready,widevine,fairplay,bbts,progressive,hd,rtmpe&onlyFree=false&platform=dotcom&query=$q"
        return runCatching { itvFrom(answerOf(url), title) }
            .onSuccess { itv[plain(title)] = Optional.ofNullable(it) }
            .getOrNull()
    }

    /** What an address answers; fails when it doesn't, or with an error. */
    private fun answerOf(url: String): String =
        http.newCall(Request.Builder().url(url).header("User-Agent", Provider.USER_AGENT).build()).execute().use { r ->
            if (r.isSuccessful) r.body.string() else throw IOException("answered " + r.code)
        }

    /**
     * A link already known without asking anyone: RTÉ (from its feed) and Channel 4 (from the name). ITVX needs
     * [itvShow] first.
     */
    fun knownLink(channelName: String, title: String): Pair<String, String>? {
        val app = appFor(channelName) ?: return null
        val want = plain(title)
        if (want.isEmpty()) return null
        return when (app.title) {
            "RTÉ Player" ->
                RteCatchUp.list
                    .firstOrNull { plain(it.title) == want }
                    ?.let { RteCatchUp.link(it) to "com.twentyfouri.tvbridge.rte" }
            "Channel 4" ->
                slug(title)
                    .takeIf { it.isNotEmpty() }
                    ?.let { "channel4://www.channel4.com/programmes/$it" to "com.channel4.ondemand" }
            "ITVX" ->
                itv[want]?.orElse(null)?.let {
                    "https://www.itv.com/watch/" + slug(it.title) + "/" + it.id to "air.ITVMobilePlayer"
                }
            else -> null
        }
    }

    /**
     * The show's own page (or, for ITVX, its latest episode) in its app, as (link, app package). Asks ITV when needed:
     * call off the screen's thread.
     */
    fun programmeLink(channelName: String, title: String): Pair<String, String>? {
        if (appFor(channelName)?.title == "ITVX" && title.isNotBlank()) itvShow(title)
        return knownLink(channelName, title)
    }

    /** Opens a link in its app. False when the app isn't on the TV or won't take it. */
    fun open(context: Context, link: Pair<String, String>): Boolean = runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(link.first))
                .setPackage(link.second)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
        .isSuccess

    /**
     * A picture for a show: ITVX's or RTÉ's own, else the series' poster from the film index. Empty when none. Call off
     * the screen's thread.
     */
    fun picture(channelName: String, title: String): String = askPicture(channelName, title).orEmpty()

    /** The same, or null when nobody could be asked, as with no internet: not kept, so the next time asks again. */
    private fun askPicture(channelName: String, title: String): String? {
        val key = plain(title)
        pictures[key]?.let {
            return it
        }
        val own =
            when (appFor(channelName)?.title) {
                "ITVX" -> itvShow(title)?.picture
                "RTÉ Player" -> RteCatchUp.list.firstOrNull { plain(it.title) == key }?.image
                else -> null
            }
        val here = runCatching { own?.takeIf { it.isNotBlank() } ?: ofHere(title) }
        // The film index only when the name is the same: its first guess for A Place in the Sun is an Italian soap.
        val found =
            here.getOrNull()
                ?: AddOns.seriesByName(title)?.takeIf { plain(it.name) == key }?.poster?.takeIf { it.isNotBlank() }
        if (found == null && here.isFailure) return null
        return found.orEmpty().also { pictures[key] = it }
    }

    /**
     * A picture of a programme on now: the show's own, or the film's when it is as long as a film and has this very
     * name. Empty when there is none, as for the news; null when nobody could be asked, as with no internet. Call off
     * the screen's thread.
     */
    fun onNowPicture(channelName: String, title: String, minutes: Long): String? {
        val bare = bareTitle(title)
        val key = plain(bare)
        if (key.isEmpty()) return ""
        onNow[key]?.let {
            return it
        }
        val show = askPicture(channelName, bare) ?: return null
        val film =
            if (show.isNotEmpty() || minutes < FILM_MINUTES) null
            else AddOns.search("movie", bare).firstOrNull { plain(it.name) == key }?.let { filmPicture(it) }
        return (film ?: show).also { onNow[key] = it }
    }

    /** The same when it has been found already, so it is there from the first moment. */
    fun onNowPicture(title: String): String = onNow[plain(bareTitle(title))].orEmpty()

    /** A guide's name for a programme without what it puts before it or after it: "FILM: Dune (2021)" is "Dune". */
    internal fun bareTitle(title: String): String = title.trim().replace(beforeTitle, "").replace(yearAfter, "").trim()

    private fun filmPicture(film: CatItem): String =
        if (film.id.startsWith("tt")) "https://images.metahub.space/background/medium/" + film.id + "/img"
        else film.poster

    private val beforeTitle = Regex("^(new|film|movie|premiere|live)\\s*[:\\-–]\\s*", RegexOption.IGNORE_CASE)
    private val yearAfter = Regex("\\s*\\(\\d{4}\\)$")
    private val onNow = ConcurrentHashMap<String, String>()
    private const val FILM_MINUTES = 75

    /** The picture of the British or Irish show of this very name, from TVmaze; null when there is none. */
    private fun ofHere(title: String): String? =
        mazePicture(answerOf("https://api.tvmaze.com/search/shows?q=" + URLEncoder.encode(title, "UTF-8")), title)

    internal fun mazePicture(text: String, title: String): String? =
        JsonParser.parseString(text).asJsonArray.firstNotNullOfOrNull { e ->
            runCatching {
                val s = e.asJsonObject.getAsJsonObject("show")
                val where =
                    (s.get("network")?.takeIf { it.isJsonObject } ?: s.get("webChannel"))
                        ?.asJsonObject
                        ?.getAsJsonObject("country")
                        ?.get("code")
                        ?.asString
                if (where !in listOf("GB", "IE") || plain(s.get("name").asString) != plain(title)) null
                else s.getAsJsonObject("image").let { it.get("original") ?: it.get("medium") }.asString
            }
                .getOrNull()
        }

    private val pictures = ConcurrentHashMap<String, String>()

    /** The channel's app when it is on this device: its package. Off the screen's thread. */
    fun installed(context: Context, app: TvAppList.TvApp): String? =
        TvAppsOnDevice.find(context).getOrNull(TvAppList.all.indexOf(app))?.packageName

    /** iPlayer's own web page for a BBC channel live; null for any other channel. */
    internal fun iplayerLive(channelName: String): String? =
        when (channelKey(channelName)) {
            "bbcone",
            "bbc1" -> "bbcone"
            "bbctwo",
            "bbc2" -> "bbctwo"
            "bbcthree",
            "bbc3" -> "bbcthree"
            "bbcfour",
            "bbc4" -> "bbcfour"
            "bbcnews" -> "bbcnews"
            "bbcscotland" -> "bbcscotland"
            "bbcalba" -> "bbcalba"
            "cbbc" -> "cbbc"
            "cbeebies" -> "cbeebies"
            "bbcparliament" -> "bbcparliament"
            else -> null
        }?.let { "https://www.bbc.co.uk/iplayer/live/$it" }

    /**
     * The channel in its app: on the channel itself when the app takes its link, else on the app's own page. Off the
     * screen's thread.
     */
    fun openChannel(context: Context, app: TvAppList.TvApp, channelName: String): Boolean {
        val pkg = installed(context, app)
        val link = iplayerLive(channelName)
        if (pkg != null && link != null) {
            val go = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.startActivity(go) }.isSuccess) {
                Report.note("Player", "$channelName: opened by its link in ${app.title}")
                return true
            }
        }
        return openApp(context, app)
    }

    /**
     * Opens the channel's app on its home page; if it isn't on the TV, the app store on a search for it. Call off the
     * screen's thread.
     */
    fun openApp(context: Context, app: TvAppList.TvApp): Boolean {
        val at = TvAppList.all.indexOf(app)
        val pkg = TvAppsOnDevice.find(context).getOrNull(at)?.packageName
        if (pkg != null && TvAppsOnDevice.open(context, pkg)) return true
        HomeGuard.pause()
        return TvAppsOnDevice.openStore(context, app)
    }
}

/**
 * RTÉ Player catch-up: the series RTÉ One and RTÉ2 showed in the last 8 days, newest first, from RTÉ's own programme
 * feeds. Each opens its page in RTÉ Player, with Watch now and All Episodes: the series link was tried on the TV (Fair
 * City, The Late Late Show, Prime Time). RTÉ marks each programme for where it may play: "WW" anywhere, "IOI" the
 * island of Ireland, "ROI" the Republic. Programmes marked for Ireland don't open in England (RTÉ Player keeps
 * loading), so they get a row of their own, not hidden.
 */
object RteCatchUp {
    /**
     * [movieId]: set for a one-off (a film or a single programme), which RTÉ Player opens by this number rather than by
     * [guid].
     */
    class Show(
        val guid: String,
        val title: String,
        val image: String,
        val anywhere: Boolean,
        val movieId: String = "",
        /** Plays in Northern Ireland as well as the Republic. */
        val island: Boolean = anywhere,
        /** RTÉ's own marks for where it plays, as sent: "ROI", "IOI", "WW"… */
        val tags: String = "",
    ) {
        val republic: Boolean
            get() = "ROI" in tags.split(", ")
    }

    var list by mutableStateOf<List<Show>>(emptyList())
        private set

    private var loadedAt = 0L

    private const val FEEDS = "https://feed.entertainment.tv.theplatform.eu/f/1uC-gC/"
    private val episodeAtEnd = Regex("\\s+S\\d+\\s*E\\d+$")
    private val http by lazy { Provider.http.newBuilder().callTimeout(30, TimeUnit.SECONDS).build() }

    private fun get(url: String): String =
        http.newCall(Request.Builder().url(url).header("User-Agent", Provider.USER_AGENT).build()).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("answered " + r.code)
            r.body.string()
        }

    /** Loads at most once an hour. */
    suspend fun load() {
        if (list.isNotEmpty() && System.currentTimeMillis() - loadedAt < 3_600_000L) return
        val fresh =
            withContext(Dispatchers.IO) {
                runCatching {
                        val now = System.currentTimeMillis()
                        val schedule =
                            get(
                                FEEDS +
                                    "rte-prd-prd-all-schedules?form=json&schema=2.15&range=1-2&maxListings=1000&byCallSign=RTEONE%7CRTE2" +
                                    "&byListingTime=" +
                                    (now - 8 * 86_400_000L) +
                                    "~" +
                                    now +
                                    "&fields=plchannelschedule\$listings.pllisting\$startTime,plchannelschedule\$listings.pllisting\$program.plprogram\$seriesId" +
                                    ",plchannelschedule\$listings.pllisting\$program.guid,plchannelschedule\$listings.pllisting\$program.plprogram\$programType"
                            )
                        val order = recent(schedule, now)
                        val shows = HashMap<String, Show>()
                        order.chunked(60).forEach { some ->
                            val text =
                                get(
                                    FEEDS +
                                        "rte-prd-prd-all-movies-series?form=json&schema=2.15&byGuid=" +
                                        some.joinToString("%7C") +
                                        "&fields=id,guid,title,rte\$defaultThumbnail,plprogram\$programType,plprogramavailability\$media.plmedia\$availabilityTags"
                                )
                            shows.putAll(details(text))
                        }
                        order.mapNotNull { shows[it] }
                    }
                    .onFailure { Report.note("RTÉ catch-up", it.message.orEmpty()) }
                    .getOrDefault(emptyList())
            }
        if (fresh.isNotEmpty()) {
            list = fresh
            loadedAt = System.currentTimeMillis()
        }
    }

    /**
     * A programme of exactly this name in RTÉ Player, whether or not it has been on TV yet; null when there is none.
     * Off the screen's thread.
     */
    fun named(title: String): Show? {
        val text =
            get(
                FEEDS +
                    "rte-prd-prd-all-movies-series?form=json&schema=2.15&byTitle=" +
                    URLEncoder.encode(title, "UTF-8").replace("+", "%20") +
                    "&fields=id,guid,title,rte\$defaultThumbnail,plprogram\$programType,plprogramavailability\$media.plmedia\$availabilityTags"
            )
        return details(text).values.firstOrNull { CatchUpApps.plain(it.title) == CatchUpApps.plain(title) }
    }

    /** The series and one-offs in the schedule, the one shown last first; programmes yet to start are left out. */
    internal fun recent(text: String, now: Long): List<String> {
        val last = HashMap<String, Long>()
        val entries = JSONObject(text).optJSONArray("entries") ?: return emptyList()
        for (i in 0 until entries.length()) {
            val listings = entries.optJSONObject(i)?.optJSONArray("plchannelschedule\$listings") ?: continue
            for (j in 0 until listings.length()) {
                val l = listings.optJSONObject(j) ?: continue
                val start = l.optLong("pllisting\$startTime")
                val program = l.optJSONObject("pllisting\$program")
                // A one-off (RTÉ calls it a movie) has no series: its own guid is used instead.
                val series =
                    program?.optString("plprogram\$seriesId").orEmpty().substringAfterLast('/').takeIf {
                        it.isNotBlank() && it != "null"
                    }
                        ?: program
                            ?.takeIf { it.optString("plprogram\$programType") == "movie" }
                            ?.let { it.optString("guid").ifBlank { it.optString("pl\$guid") } }
                            .orEmpty()
                if (series.isBlank() || start > now) continue
                if (start > (last[series] ?: 0L)) last[series] = start
            }
        }
        return last.entries.sortedByDescending { it.value }.map { it.key }
    }

    /** Series with episodes to watch, and one-offs, by guid. The weather and the Angelus are left out. */
    internal fun details(text: String): Map<String, Show> {
        val out = HashMap<String, Show>()
        val entries = JSONObject(text).optJSONArray("entries") ?: return out
        for (i in 0 until entries.length()) {
            val e = entries.optJSONObject(i) ?: continue
            val guid = e.optString("guid")
            val title = e.optString("title")
            val type = e.optString("plprogram\$programType")
            if (guid.isBlank() || (type != "series" && type != "movie")) continue
            if (title.startsWith("Weather") || title.contains("Weather (") || title == "The Angelus") continue
            val places = HashSet<String>()
            val media = e.optJSONArray("plprogramavailability\$media")
            for (j in 0 until (media?.length() ?: 0)) {
                val tags = media!!.optJSONObject(j)?.optJSONArray("plmedia\$availabilityTags") ?: continue
                for (k in 0 until tags.length()) places += tags.optString(k)
            }
            if (places.none { it == "WW" || it == "IOI" || it == "ROI" }) continue
            val old = out[guid]
            // A one-off's title carries " S1 E1", which isn't shown; RTÉ Player opens it by the number ending its id.
            val movieId = if (type == "movie") e.optString("id").substringAfterLast('/').filter { it.isDigit() } else ""
            if (type == "movie" && movieId.isEmpty()) continue
            val shown = if (type == "movie") title.replace(episodeAtEnd, "") else title
            val show =
                Show(
                    guid,
                    shown,
                    e.optString("rte\$defaultThumbnail"),
                    "WW" in places,
                    movieId,
                    island = "WW" in places || "IOI" in places,
                    tags = places.sorted().joinToString(", "),
                )
            if (old == null || (show.anywhere && !old.anywhere) || (show.island && !old.island)) out[guid] = show
        }
        return out
    }

    private val accents = Regex("\\p{Mn}+")
    private val betweenWords = Regex("[^a-z0-9]+")

    fun link(show: Show): String {
        val slug =
            Normalizer.normalize(show.title, Normalizer.Form.NFD)
                .replace(accents, "")
                .lowercase()
                .replace(betweenWords, "-")
                .trim('-')
                .ifBlank { "x" }
        // Tried on the TV: a one-off opens by movie/<any slug>/<its number>, a series by series/<any slug>/<guid>.
        if (show.movieId.isNotEmpty())
            return "https://www.rte.ie/rpng-static/ctv/androidTv/movie/" + slug + "/" + show.movieId
        return "https://www.rte.ie/rpng-static/ctv/androidTv/series/" + slug + "/" + show.guid
    }

    fun open(context: Context, show: Show) {
        val ok = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(link(show)))
                    .setPackage("com.twentyfouri.tvbridge.rte")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
            .isSuccess
        if (!ok) TvAppsOnDevice.openStore(context, "RTÉ Player")
    }
}

/** Pluto TV's live channels in the UK, from Pluto's own list; each opens straight into Pluto TV playing it. */
object PlutoChannels {
    class Ch(val number: Int, val name: String, val slug: String, val logo: String)

    var list by mutableStateOf<List<Ch>>(emptyList())
        private set

    private val http by lazy { Provider.http.newBuilder().callTimeout(20, TimeUnit.SECONDS).build() }

    suspend fun load() {
        if (list.isNotEmpty()) return
        val fresh =
            withContext(Dispatchers.IO) {
                runCatching {
                        val text =
                            http
                                .newCall(
                                    Request.Builder()
                                        .url("https://api.pluto.tv/v2/channels.json")
                                        .header("User-Agent", Provider.USER_AGENT)
                                        .build()
                                )
                                .execute()
                                .use { r ->
                                    if (!r.isSuccessful) throw IllegalStateException("answered " + r.code)
                                    r.body.string()
                                }
                        parse(text)
                    }
                    .onFailure { Report.note("Pluto", it.message.orEmpty()) }
                    .getOrDefault(emptyList())
            }
        if (fresh.isNotEmpty()) list = fresh
    }

    /** Pluto's list: the numbered channels in number order, leaving out the ones made for other makers' TVs. */
    internal fun parse(text: String): List<Ch> {
        val a = JSONArray(text)
        val out = ArrayList<Ch>()
        for (i in 0 until a.length()) {
            val c = a.optJSONObject(i) ?: continue
            val number = c.optInt("number")
            val slug = c.optString("slug")
            val category = c.optString("category")
            if (number <= 0 || slug.isBlank() || category == "Samsung" || category == "Xiaomi TV") continue
            out += Ch(number, c.optString("name"), slug, c.optJSONObject("colorLogoPNG")?.optString("path").orEmpty())
        }
        return out.sortedBy { it.number }
    }

    fun open(context: Context, ch: Ch) {
        val ok = runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://pluto.tv/uk/live-tv/" + ch.slug))
                    .setPackage("tv.pluto.android")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
            .isSuccess
        if (!ok) TvAppsOnDevice.openStore(context, "Pluto TV")
    }
}

/**
 * Which row of apps on Home an app belongs in, from its name and package: so an app installed later (YouTube, Spotify,
 * Virgin Media Player) lands in the right row by itself.
 */
object AppKinds {
    private val tv =
        listOf(
            "iplayer",
            "itv",
            "channel4",
            "channel 4",
            "demand5",
            "my5",
            "channel5",
            "rte",
            "rté",
            "virgin",
            "uktv",
            "pluto",
            "stv",
            "freely",
            "tg4",
            "s4c",
            "opapp",
            "sky news",
            "gb news",
            "tvbridge",
            "live tv",
        )
    private val films =
        listOf(
            "netflix",
            "prime video",
            "avod",
            "firebat",
            "disney",
            "youtube",
            "smarttube",
            "now tv",
            "nowtv",
            "paramount",
            "apple tv",
            "britbox",
            "stremio",
            "plex",
            "jellyfin",
            "emby",
            "kodi",
            "tubi",
            "rakuten",
            "mubi",
            "hayu",
            "discovery+",
            "crunchyroll",
        )
    private val music =
        listOf("spotify", "music", "tidal", "deezer", "soundcloud", "audible", "tunein", "radio", "podcast")

    /** Fire TV's own tools that show as apps: kept with the TV's settings, not on Home. */
    private val tools = listOf("quick settings", "screen saver", "screensaver")

    fun isTool(app: DeviceApps.App): Boolean = tools.any { app.name.lowercase().contains(it) }

    fun of(app: DeviceApps.App): String {
        val n = (app.name + " " + app.packageName).lowercase()
        return when {
            isTool(app) -> "tool"
            music.any { n.contains(it) } && !n.contains("youtube") -> "music"
            tv.any { n.contains(it) } -> "tv"
            films.any { n.contains(it) } -> "films"
            else -> "other"
        }
    }
}

/**
 * The order of the apps on Home, as the person arranged it: hold OK on an app, then move it along its row or into
 * another row. Apps never moved keep their places in name order after the ones that were. Kept on this TV.
 */
object AppOrder {
    /** The app rows on Home, top to bottom. */
    val rows = listOf("tv", "films", "music", "other")

    /** Goes up each time the order changes, so Home shows it at once. */
    var changes by mutableStateOf(0)
        private set

    private fun prefs(context: Context) = context.getSharedPreferences("home_apps", Context.MODE_PRIVATE)

    /** The row an app is in: where the person put it, or else what it is. */
    fun kindOf(context: Context, app: DeviceApps.App): String {
        val kind = AppKinds.of(app)
        if (kind == "tool") return kind
        return prefs(context).getString("kind:" + app.packageName, null)?.takeIf { it in rows } ?: kind
    }

    /** The apps sorted into their rows, each row in the person's order. */
    fun arrange(context: Context, apps: List<DeviceApps.App>): Map<String, List<DeviceApps.App>> {
        val order = prefs(context).getString("order", "").orEmpty().split('\n').filter { it.isNotBlank() }
        return arrange(apps.map { it to kindOf(context, it) }, order)
    }

    /** As above, given each app's row and the saved order (packages, first first). */
    internal fun arrange(
        apps: List<Pair<DeviceApps.App, String>>,
        order: List<String>,
    ): Map<String, List<DeviceApps.App>> {
        val place = order.withIndex().associate { (i, p) -> p to i }
        return rows.associateWith { row ->
            apps
                .filter { it.second == row }
                .map { it.first }
                .sortedWith(compareBy({ place[it.packageName] ?: Int.MAX_VALUE }, { it.name.lowercase() }))
        }
    }

    /**
     * Moves [pkg] one place along its row ([dx] -1 or 1) or into the row above or below ([dy] -1 or 1), at the same
     * place along. Gives back the new rows (packages), or null when it can't go that way.
     */
    internal fun moved(rowsNow: Map<String, List<String>>, pkg: String, dx: Int, dy: Int): Map<String, List<String>>? {
        val from = rows.firstOrNull { pkg in rowsNow[it].orEmpty() } ?: return null
        val list = rowsNow[from].orEmpty().toMutableList()
        val i = list.indexOf(pkg)
        val out = rowsNow.toMutableMap()
        if (dx != 0) {
            val j = i + dx
            if (j !in list.indices) return null
            list[i] = list[j]
            list[j] = pkg
            out[from] = list
            return out
        }
        val to = rows.getOrNull(rows.indexOf(from) + dy) ?: return null
        list.removeAt(i)
        val target = rowsNow[to].orEmpty().toMutableList()
        target.add(minOf(i, target.size), pkg)
        out[from] = list
        out[to] = target
        return out
    }

    /** Moves an app on Home and keeps the new order. True when it moved. */
    fun move(context: Context, apps: List<DeviceApps.App>, pkg: String, dx: Int, dy: Int): Boolean {
        val now = arrange(context, apps).mapValues { (_, list) -> list.map { it.packageName } }
        val next = moved(now, pkg, dx, dy) ?: return false
        val edit = prefs(context).edit()
        edit.putString("order", rows.flatMap { next[it].orEmpty() }.joinToString("\n"))
        if (dy != 0) {
            val row = rows.first { pkg in next[it].orEmpty() }
            val app = apps.first { it.packageName == pkg }
            if (row == AppKinds.of(app)) edit.remove("kind:$pkg") else edit.putString("kind:$pkg", row)
        }
        edit.apply()
        changes++
        return true
    }
}

/** KueTV's drawn pictures for the device's settings, on the same 24-unit grid and line as the shared Kue icons. */
object TvSettingIcons {
    const val PLACE =
        "M12 21.5c-4.3-4.6-6.8-8-6.8-11.5a6.8 6.8 0 0 1 13.6 0c0 3.5-2.5 6.9-6.8 11.5zM12 7.6a2.5 2.5 0 1 0 0 5 2.5 2.5 0 1 0 0-5z"
    const val WIFI = "M2.5 9a14 14 0 0 1 19 0M5.5 12.3a9.5 9.5 0 0 1 13 0M8.6 15.6a5 5 0 0 1 6.8 0M12 19.2v.1"
    const val REMOTE =
        "M9 2.5h6a2 2 0 0 1 2 2v15a2 2 0 0 1-2 2H9a2 2 0 0 1-2-2v-15a2 2 0 0 1 2-2zM12 6a2.5 2.5 0 1 0 0 5 2.5 2.5 0 1 0 0-5zM10 14.5h.1M14 14.5h.1M10 17.5h.1M14 17.5h.1"
    const val EQUIPMENT = "M3.5 3.5h17v10h-17zM2.5 17h19v3.5h-19zM6 18.8h.1M18 18.8h.1"
    const val DISPLAY = "M3 4.5h18v12H3zM8.5 20.5h7M12 16.5v4"
    const val SOUND = "M4 9.5h3.5L12 5.5v13l-4.5-4H4zM15.5 9a4 4 0 0 1 0 6M18 6.5a7.5 7.5 0 0 1 0 11"
    const val SCREENSAVER = "M19.5 14.5A8 8 0 1 1 9.5 4.5a6.5 6.5 0 0 0 10 10z"
    const val ACCESS =
        "M12 3.5a1.8 1.8 0 1 0 0 3.6 1.8 1.8 0 1 0 0-3.6zM5 9l7 1.5L19 9M12 10.5v4.5M12 15l-3 5.5M12 15l3 5.5"
    const val STORAGE = "M3.5 13.5l2.5-8h12l2.5 8v5h-17zM3.5 13.5h17M16.5 16h.1"
    const val CLOCK = "M12 3.5a8.5 8.5 0 1 0 0 17 8.5 8.5 0 1 0 0-17zM12 7.5V12l3 2"
    const val AERIAL = "M12 4v17M8.5 21h7M5 6.5h14M6.5 10h11M8 13.5h8"
    const val TV = "M3 6.5h18v12H3zM8 2.5l4 4 4-4M7.5 21h9"
    const val SUBTITLES = "M3 5h18v14H3zM6.5 12.5h4M13 12.5h4.5M6.5 15.5h6.5M15.5 15.5h2"
    const val PALETTE =
        "M12 3a9 9 0 1 0 0 18c1.2 0 1.8-.8 1.8-1.7 0-1.2-1-1.6-1-2.6 0-.9.7-1.6 1.6-1.6H17a4 4 0 0 0 4-4C21 6.7 17 3 12 3zM7.5 11.5h.1M10 7.5h.1M14.5 7.5h.1M17 11h.1"
    const val TEXT = "M4 6.5V4.5h11v2M9.5 4.5v15M7 19.5h5M14 12v-1.5h6.5v1.5M17.25 10.5v9M15.5 19.5h3.5"
    const val REWIND = "M11.5 6.5L4.5 12l7 5.5zM20 6.5L13 12l7 5.5z"
    const val SYNC = "M19.5 12A7.5 7.5 0 0 1 6.2 16.8M4.5 12A7.5 7.5 0 0 1 17.8 7.2M17.8 3.5v3.7h-3.7M6.2 20.5v-3.7h3.7"
    const val UPDATE = "M12 3.5v11M7.5 10l4.5 4.5 4.5-4.5M4.5 15v5h15v-5"
}
