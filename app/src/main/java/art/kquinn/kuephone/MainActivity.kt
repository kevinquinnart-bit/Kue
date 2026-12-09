package art.kquinn.kuephone

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.UserHandle
import android.os.UserManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    /** A widget waiting on Android's yes (bind) or its own set-up page (configure): its number, or -1. */
    private var pendingWidget = -1

    private val askHome = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        Nav.isHome = isDefaultHome(this)
        Report.note("home screen chosen: " + Nav.isHome)
        // Android's own question didn't make it so (some phones only offer their settings page): open that page.
        if (!Nav.isHome) openHomeSettings()
    }

    private val bindWidget = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val id = pendingWidget
        if (id < 0) return@registerForActivityResult
        if (r.resultCode == RESULT_OK) {
            val info = Widgets.info(id)
            if (info != null) configure(id, info) else { Widgets.delete(id); pendingWidget = -1 }
        } else {
            Report.note("widget not allowed")
            Widgets.delete(id)
            pendingWidget = -1
        }
    }

    private val appsChanged = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            Apps.forget(packageName)
            val own = user == Process.myUserHandle()
            val serial = getSystemService(UserManager::class.java).getSerialNumberForUser(user)
            Store.update { l ->
                val left = l.keys().filterNot { k -> k.startsWith("$packageName/") && (if (own) !k.contains('@') else k.endsWith("@$serial")) }
                l.prune(left.toSet())
            }
            reload()
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            Apps.forget(packageName)
            reload {
                if (Phone.newAppsHome && user == Process.myUserHandle()) {
                    Apps.all.firstOrNull { it.pkg == packageName && !it.otherProfile }?.let { e -> Store.update { it.addApp(e.key) } }
                }
            }
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            Apps.forget(packageName)
            // An update can rename the app's opening screen: its old one comes off the home screen.
            reload {
                if (user == Process.myUserHandle()) Store.update { l ->
                    l.prune(l.keys().filterNot { k -> k.startsWith("$packageName/") && !k.contains('@') && k !in Apps.byKey }.toSet())
                }
            }
        }

        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = reload()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingWidget = savedInstanceState?.getInt("pendingWidget", -1) ?: -1
        // The wallpaper shows through, with light writing in the status and navigation bars.
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.TRANSPARENT))
        Report.init(this)
        KueSettings.init(this)
        Phone.init(this)
        Store.init(this)
        Widgets.init(this)
        runCatching { getSystemService(LauncherApps::class.java).registerCallback(appsChanged, Handler(Looper.getMainLooper())) }
        lifecycleScope.launch {
            Apps.load(this@MainActivity)
            starterLayout()
        }
        setContent { Ui.App(onAddWidget = ::addWidget, onChooseHome = ::chooseHome) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("pendingWidget", pendingWidget)
    }

    override fun onDestroy() {
        runCatching { getSystemService(LauncherApps::class.java).unregisterCallback(appsChanged) }
        super.onDestroy()
    }

    /** Home pressed while KuePhone is showing: close whatever is open and go back to the top. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_HOME)) Nav.home()
    }

    override fun onStart() {
        super.onStart()
        runCatching { Widgets.host.startListening() }.onFailure { Report.note("widgets couldn't start: " + it.message) }
    }

    override fun onResume() {
        super.onResume()
        Nav.isHome = isDefaultHome(this)
        // Not every visit home: at most once an hour, so the home screen never waits on the internet.
        val now = SystemClock.elapsedRealtime()
        if (lastUpdateCheck == 0L || now - lastUpdateCheck > 60 * 60_000L) {
            lastUpdateCheck = now
            lifecycleScope.launch(Dispatchers.IO) { Updates.checkAndFetch(applicationContext) }
        }
    }

    /** Leaving the home screen (an app opened): widgets stop updating, and a downloaded update goes on. */
    override fun onStop() {
        super.onStop()
        runCatching { Widgets.host.stopListening() }
        if (!isChangingConfigurations) Updates.installIfReady(applicationContext)
    }

    private fun reload(then: () -> Unit = {}) {
        lifecycleScope.launch {
            Apps.load(this@MainActivity)
            then()
        }
    }

    /**
     * The first time KuePhone opens: the dock gets the phone's own calls, texts, web, camera and contacts apps, and
     * the Kue apps on the phone go in a Kue folder, so the home screen isn't empty. Everything else is in All apps.
     */
    private fun starterLayout() {
        if (Phone.started() || !Apps.loaded || Apps.all.isEmpty()) return
        Phone.markStarted()
        if (Store.layout.home.isNotEmpty() || Store.layout.dock.isNotEmpty()) return
        val wants = listOf(
            Intent(Intent.ACTION_DIAL),
            Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("smsto:")),
            Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.example.com")).addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
            Intent(Intent.ACTION_VIEW, android.provider.ContactsContract.Contacts.CONTENT_URI),
        )
        val dock = wants.mapNotNull { Apps.forIntent(this, it)?.key }.distinct().take(Layout.DOCK_MAX).map { AppItem(it) }
        val kue = Apps.all.filter { it.pkg.startsWith("art.kquinn.") && !it.otherProfile && it.key !in dock.map { d -> d.key } }.map { it.key }
        val home = when {
            kue.size >= 2 -> listOf<Item>(FolderItem(Store.newId(), "Kue", kue))
            kue.size == 1 -> listOf<Item>(AppItem(kue[0]))
            else -> emptyList()
        }
        Store.update { it.copy(dock = dock, home = home) }
        Report.note("starter layout: dock " + dock.size + ", Kue apps " + kue.size)
    }

    // ---- Choosing KuePhone as the home screen -------------------------------------------------------------------

    private fun chooseHome() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val roles = getSystemService(android.app.role.RoleManager::class.java)
            if (roles != null && roles.isRoleAvailable(android.app.role.RoleManager.ROLE_HOME) && !roles.isRoleHeld(android.app.role.RoleManager.ROLE_HOME)) {
                if (runCatching { askHome.launch(roles.createRequestRoleIntent(android.app.role.RoleManager.ROLE_HOME)) }.isSuccess) return
            }
        }
        openHomeSettings()
    }

    private fun openHomeSettings() {
        val pages = listOf(Intent(android.provider.Settings.ACTION_HOME_SETTINGS), Intent(android.provider.Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
        for (p in pages) if (runCatching { startActivity(p) }.isSuccess) {
            Ui.say("Pick KuePhone as the home app")
            return
        }
    }

    // ---- Putting a widget on ------------------------------------------------------------------------------------

    /** Asks Android for a number for the widget, then its app's yes, then its own set-up page, then puts it on. */
    private fun addWidget(info: AppWidgetProviderInfo) {
        val id = runCatching { Widgets.host.allocateAppWidgetId() }.getOrElse {
            Report.note("widget number refused: " + it.message)
            Ui.say("Android didn't give the widget a place. Try again.")
            return
        }
        pendingWidget = id
        val allowed = runCatching { Widgets.manager.bindAppWidgetIdIfAllowed(id, info.profile, info.provider, null) }.getOrDefault(false)
        if (allowed) { configure(id, info); return }
        val ask = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
        runCatching { bindWidget.launch(ask) }.onFailure {
            Report.note("widget yes couldn't be asked: " + it.message)
            Widgets.delete(id)
            pendingWidget = -1
        }
    }

    private fun configure(id: Int, info: AppWidgetProviderInfo) {
        val optional = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0
        if (info.configure != null && !optional) {
            pendingWidget = id
            val started = runCatching { Widgets.host.startAppWidgetConfigureActivityForResult(this, id, 0, CONFIGURE, null) }
            if (started.isSuccess) return
            Report.note("widget set-up page couldn't open: " + started.exceptionOrNull()?.message)
        }
        place(id, info)
    }

    private fun place(id: Int, info: AppWidgetProviderInfo) {
        pendingWidget = -1
        Store.update { it.addWidget(WidgetSlot(id, Widgets.startHeight(this, info))) }
        Report.note("widget on: " + info.provider.flattenToShortString())
        Nav.home()
    }

    @Deprecated("Widget set-up pages answer through the old way: AppWidgetHost only offers that.")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != CONFIGURE) return
        val id = data?.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingWidget)?.takeIf { it >= 0 } ?: pendingWidget
        if (id < 0) return
        val info = Widgets.info(id)
        if (resultCode == RESULT_OK && info != null) place(id, info)
        else {
            Report.note("widget set-up cancelled")
            Widgets.delete(id)
            pendingWidget = -1
        }
    }

    companion object {
        private const val CONFIGURE = 4712
        private var lastUpdateCheck = 0L
    }
}
