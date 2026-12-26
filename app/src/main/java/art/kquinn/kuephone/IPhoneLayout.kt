// v2026.12.26
package art.kquinn.kuephone

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.provider.Telephony
import android.telecom.TelecomManager
import org.json.JSONObject

/**
 * The iPhone layout. Switched on, KuePhone looks like an iPhone's home screen: four across, six rows, squircle icons
 * with names, a dock of four with no names, page dots and the Search pill above the dock. It is a profile of its own
 * ("iPhone"), made the first time from this person's own apps: the weather across the top of page 1, then their
 * everyday apps (calendar, photos, mail, clock, maps and the rest, whichever this phone has, then the ones they open
 * most); page 2 holds their own folders, most used first; the dock their phone, messages, browser and camera. Their
 * changes to it are kept for next time. Switched off, the home screen and the look they had come back.
 */
object IPhoneLayout {
    const val NAME = "iPhone"

    val on: Boolean
        get() = Phone.activeProfile == NAME

    val STYLES = listOf("KuePhone", "iPhone", "Simple")

    /** Which home screen style is showing: 0 KuePhone (the person's own), 1 iPhone, 2 Simple. */
    fun style(): Int =
        when (Phone.activeProfile) {
            NAME -> 1
            SimpleLayout.NAME -> 2
            else -> 0
        }

    fun chooseStyle(context: Context, n: Int) {
        if (n == style() && !(n == 2 && SimpleLayout.outdated(context))) return
        if (style() != 0 && n != style()) leave(context)
        when (n) {
            1 -> use(context)
            2 -> SimpleLayout.use(context)
            else -> {}
        }
        Dialler.sync(context)
    }

    /** Switches the iPhone layout on, making it the first time. */
    fun use(context: Context) {
        Profiles.start()
        keepLook(context)
        if (Phone.profiles.none { it.name == NAME }) {
            val made = build(context, Store.layout)
            Phone.chooseProfiles(
                Phone.profiles + Profiles.Profile(NAME, made.toJson()),
                Phone.activeProfile,
                Phone.profileWhy,
            )
        }
        applyLook()
        Profiles.switchTo(NAME, "")
        Ui.say("iPhone layout on. Switch it off in Settings › KuePhone › Profiles.")
    }

    /** Back to the person's first profile and the look they had before (from the iPhone or Simple home screen). */
    fun leave(context: Context) {
        restoreLook(context)
        val back =
            Phone.profiles.firstOrNull { it.name != NAME && it.name != SimpleLayout.NAME }
                ?: Phone.profiles.firstOrNull { it.name != Phone.activeProfile }
                ?: return
        Profiles.switchTo(back.name, "")
    }

    private fun build(context: Context, from: Layout): Layout {
        val pm = context.packageManager
        fun keyOf(pkg: String?): String? = pkg?.let { p ->
            Apps.all.firstOrNull { it.pkg == p && it.key !in Phone.hidden }?.key
        }
        fun resolved(i: Intent): String? = runCatching {
            pm.resolveActivity(i, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName?.takeIf {
                it != "android"
            }
        }
            .getOrNull()
        // A Kue app for the job first (KueDiary, KuePhotos, KueSounds…).
        fun category(c: String): String? =
            KueFirst.forKind(c)?.pkg ?: resolved(Intent.makeMainSelectorActivity(Intent.ACTION_MAIN, c))

        val dialer = runCatching {
            context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        }
            .getOrNull()
        val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val browser =
            resolved(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
            )
        val camera = resolved(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        val dock = listOf(dialer, sms, browser, camera).mapNotNull { keyOf(it) }.distinct().take(4)

        val everyday =
            listOf(
                    category(Intent.CATEGORY_APP_CALENDAR),
                    category(Intent.CATEGORY_APP_GALLERY),
                    category(Intent.CATEGORY_APP_EMAIL),
                    resolved(Intent(AlarmClock.ACTION_SHOW_ALARMS)),
                    category(Intent.CATEGORY_APP_MAPS),
                    "com.google.android.keep",
                    category(Intent.CATEGORY_APP_CONTACTS),
                    category(Intent.CATEGORY_APP_MUSIC),
                    category(Intent.CATEGORY_APP_CALCULATOR),
                    "com.whatsapp",
                    "com.google.android.youtube",
                    "com.android.vending",
                    resolved(Intent(Settings.ACTION_SETTINGS)),
                )
                .mapNotNull { keyOf(it) }
        // Then the ones this person opens most, to fill four rows.
        val first = (everyday + Phone.mostUsed(24)).filter { it !in dock && Apps.byKey[it] != null }.distinct().take(16)

        // Their own folders, the most used first.
        val folders =
            (from.home + from.dock)
                .filterIsInstance<FolderItem>()
                .filter { it.apps.isNotEmpty() }
                .distinctBy { it.id }
                .sortedByDescending { f -> f.apps.sumOf { Phone.usesOf(it) } }

        val base =
            Layout(
                home = first.map { AppItem(it) } + PageBreak("iphone-page-2") + folders,
                dock = dock.map { AppItem(it) },
                pageCount = 2,
                gridded = false,
                panels = emptyList(),
            )
        // The weather across the top of page 1, as an iPhone's weather widget.
        val withWeather = base.addPanelWidget(Panels.WEATHER, 0)
        val id = withWeather.panelWidgets.keys.minOrNull() ?: return base
        return withWeather.copy(
            widgets =
                withWeather.widgets.map { if (it.widgetId == id) it.copy(heightDp = 150, row = 0, col = 0) else it }
        )
    }

    // The look

    private fun prefs(context: Context) = context.getSharedPreferences("iphone", Context.MODE_PRIVATE)

    /** Keeps the look as it is now, so switching off brings it back (only on the person's own home screen). */
    fun keepLook(context: Context) {
        if (style() != 0) return
        val o =
            JSONObject()
                .put("background", Phone.background)
                .put("iconStep", Phone.iconStep)
                .put("iconAsked", Phone.iconAsked)
                .put("dockIcons", Phone.dockIconPct)
                .put("locked", Phone.layoutLocked)
                .put("textStep", KueSettings.textStep)
                .put("columns", Phone.columns)
                .put("rows", Phone.rows)
                .put("labels", Phone.labels)
                .put("iconShape", Phone.iconShape)
                .put("dockColumns", Phone.dockColumns)
                .put("dockRows", Phone.dockRows)
                .put("dockNames", Phone.dockNames)
                .put("pageDots", Phone.pageDots)
                .put("homeSearchBar", Phone.homeSearchBar)
                .put("searchAtBottom", Phone.searchAtBottom)
                .put("dockStyle", Phone.dockStyle)
                .put("boxGap", Phone.boxGap)
                .put("sides", Phone.sideDp.toDouble())
        prefs(context).edit().putString("before", o.toString()).apply()
    }

    private fun applyLook() {
        Phone.chooseColumns(4)
        Phone.chooseRows(6)
        Phone.chooseLabels(true)
        Phone.chooseIconShape(IconLook.SHAPES.indexOf("Squircle").coerceAtLeast(0))
        Phone.chooseDockColumns(4)
        Phone.chooseDockRows(1)
        Phone.sizeDockIcons(100)
        Phone.chooseDockNames(false)
        Phone.choosePageDots(true)
        Phone.chooseHomeSearchBar(true)
        Phone.chooseSearchAtBottom(true)
    }

    private fun restoreLook(context: Context) {
        val o = runCatching { JSONObject(prefs(context).getString("before", null) ?: return) }.getOrNull() ?: return
        Phone.chooseColumns(o.optInt("columns", 5))
        Phone.chooseRows(o.optInt("rows", 10))
        Phone.chooseLabels(o.optBoolean("labels", true))
        Phone.chooseIconShape(o.optInt("iconShape", 1))
        Phone.chooseDockColumns(o.optInt("dockColumns", 5))
        Phone.chooseDockRows(o.optInt("dockRows", 2))
        Phone.chooseDockNames(o.optBoolean("dockNames", true))
        Phone.choosePageDots(o.optBoolean("pageDots", true))
        Phone.chooseHomeSearchBar(o.optBoolean("homeSearchBar", false))
        Phone.chooseSearchAtBottom(o.optBoolean("searchAtBottom", true))
        Phone.chooseOnePage(null)
        if (o.has("dockStyle")) Phone.chooseDockStyle(o.getInt("dockStyle"))
        if (o.has("boxGap")) Phone.chooseBoxGap(o.getInt("boxGap"))
        if (o.has("sides")) {
            Phone.pullSides(o.getDouble("sides").toFloat())
            Phone.keepSides()
        }
        if (o.has("background")) Phone.chooseBackground(o.getInt("background"))
        if (o.has("iconStep")) {
            Phone.chooseIconStep(o.optInt("iconAsked", o.getInt("iconStep")))
            Phone.fitIconStep(o.getInt("iconStep"))
        }
        Phone.sizeDockIcons(o.optInt("dockIcons", 100))
        // The Simple home screen locks it; one kept before that was kept with the rest was not locked.
        Phone.chooseLayoutLocked(o.optBoolean("locked", false))
        if (o.has("textStep")) KueSettings.chooseTextStep(o.getInt("textStep"))
    }
}
