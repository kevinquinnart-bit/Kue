// v2026.12.24
package art.kquinn.kuephone

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserManager
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.io.File
import okhttp3.Request
import org.json.JSONObject

/**
 * Shortcuts on the home screen: web pages put there from Chrome ("Add to home screen"), and an app's own shortcuts the
 * person pinned from its hold menu. Each is kept as a key "pin:<app>:<id>" so it can sit in the grid, the dock and
 * folders like any app. Its name and picture are kept too, so it still shows if Android stops handing over shortcuts
 * (when KuePhone isn't the chosen home screen).
 */
object Pins {
    data class Pin(val pkg: String, val id: String, val label: String, val serial: Long)

    private var prefs: SharedPreferences? = null
    private var pins: Map<String, Pin> = emptyMap()

    fun init(context: Context) {
        val p = context.applicationContext.getSharedPreferences("pins", Context.MODE_PRIVATE)
        prefs = p
        pins =
            runCatching {
                    val o = JSONObject(p.getString("pins", "{}")!!)
                    o.keys().asSequence().associateWith { k ->
                        val x = o.getJSONObject(k)
                        Pin(x.getString("p"), x.getString("i"), x.optString("l", "Shortcut"), x.optLong("u", -1L))
                    }
                }
                .getOrDefault(emptyMap())
    }

    private fun save() {
        val o = JSONObject()
        pins.forEach { (k, v) ->
            o.put(k, JSONObject().put("p", v.pkg).put("i", v.id).put("l", v.label).put("u", v.serial))
        }
        prefs?.edit()?.putString("pins", o.toString())?.apply()
    }

    fun isPin(key: String) = key.startsWith("pin:")

    /** Forgets the website or shortcut [key] and its picture (it has been deleted from the home screen). */
    fun forget(context: Context, key: String) {
        if (key !in pins) return
        pins = pins - key
        save()
        runCatching { file(context, key).delete() }
    }

    /**
     * A website of the person's own choosing, put on the home screen from KuePhone itself: kept as "pin:web:<address>"
     * with its name; the site's own picture is fetched out of sight. Gives back its key.
     */
    fun addWeb(context: Context, address: String, name: String): String? {
        val a = address.trim()
        if (a.isEmpty() || ' ' in a || '.' !in a) return null
        val url = if (a.startsWith("http://") || a.startsWith("https://")) a else "https://$a"
        val key = "pin:web:$url"
        val host = runCatching { Uri.parse(url).host }.getOrNull()?.removePrefix("www.") ?: url
        val label = name.trim().ifEmpty { host.substringBefore('.').replaceFirstChar { it.uppercase() } }
        pins = pins + (key to Pin("web", url, label, -1L))
        save()
        val app = context.applicationContext
        Thread(
                {
                    runCatching {
                        val req =
                            Request.Builder()
                                .url("https://www.google.com/s2/favicons?sz=128&domain_url=" + Uri.encode(url))
                                .build()
                        Net.http.newCall(req).execute().use { r ->
                            val bytes = r.body.bytes()
                            val b = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            if (b != null)
                                file(app, key).outputStream().use {
                                    Bitmap.createScaledBitmap(b, 192, 192, true)
                                        .compress(Bitmap.CompressFormat.PNG, 100, it)
                                }
                        }
                        Handler(Looper.getMainLooper()).post { Apps.redrawIcons() }
                    }
                        .onFailure { Report.note("website picture: " + it.message) }
                },
                "web-icon",
            )
            .start()
        Report.note("website added: $host")
        return key
    }

    fun keys(): Set<String> = pins.keys

    fun label(key: String): String? = pins[key]?.label

    /** Keeps the shortcut [s] (name, picture) and gives back its key. */
    fun remember(context: Context, s: ShortcutInfo): String {
        val um = context.getSystemService(UserManager::class.java)
        val own = s.userHandle == Process.myUserHandle()
        val serial = um.getSerialNumberForUser(s.userHandle)
        val key = "pin:" + s.`package` + ":" + s.id + if (own) "" else "@$serial"
        pins = pins + (key to Pin(s.`package`, s.id, (s.shortLabel ?: s.longLabel ?: "Shortcut").toString(), serial))
        save()
        runCatching {
            val la = context.getSystemService(LauncherApps::class.java)
            val d = la.getShortcutIconDrawable(s, context.resources.displayMetrics.densityDpi)
            if (d != null)
                file(context, key).outputStream().use {
                    d.toBitmap(192, 192).compress(Bitmap.CompressFormat.PNG, 100, it)
                }
        }
            .onFailure { Report.note("shortcut picture: " + it.message) }
        return key
    }

    private fun file(context: Context, key: String): File {
        val dir = File(context.filesDir, "pins")
        dir.mkdirs()
        return File(dir, key.hashCode().toUInt().toString(16) + ".png")
    }

    fun icon(context: Context, key: String, px: Int): ImageBitmap? {
        val f = file(context, key)
        if (!f.exists()) return null
        return runCatching {
            val b = BitmapFactory.decodeFile(f.path) ?: return null
            Bitmap.createScaledBitmap(b, px, px, true).asImageBitmap()
        }
            .getOrNull()
    }

    fun open(context: Context, key: String, from: Rect?) {
        val p = pins[key] ?: return
        // A website added in KuePhone: opened in the chosen browser (Settings › Search browser), else the phone's own.
        if (p.pkg == "web") {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(p.id)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            Phone.searchBrowser?.let { i.setPackage(it) }
            if (runCatching { context.startActivity(i) }.isFailure)
                runCatching { context.startActivity(i.setPackage(null)) }
                    .onFailure { Ui.say("No browser could open " + p.label) }
            return
        }
        val um = context.getSystemService(UserManager::class.java)
        val user = um.getUserForSerialNumber(p.serial) ?: Process.myUserHandle()
        runCatching { context.getSystemService(LauncherApps::class.java).startShortcut(p.pkg, p.id, from, null, user) }
            .onFailure {
                Report.note("shortcut " + p.pkg + " " + p.id + ": " + it.message)
                Ui.say(
                    if (Nav.isHome) "That shortcut no longer works"
                    else "Shortcuts open once KuePhone is your home screen"
                )
            }
    }
}

/**
 * Android's question "put this on the home screen?" (Chrome's "Add to home screen", an app's "Add widget"): KuePhone,
 * as the chosen home screen, takes it straight away and says so.
 */
class PinActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Report.init(this)
        Phone.init(this)
        Pins.init(this)
        Store.init(this)
        Widgets.init(this)
        val la = getSystemService(LauncherApps::class.java)
        val req = runCatching { la.getPinItemRequest(intent) }.getOrNull()
        // Every request written to the report, so a shortcut that doesn't arrive can be traced.
        Report.note(
            "pin request: " +
                (if (req == null) "none in it"
                else if (!req.isValid) "no longer valid"
                else if (req.requestType == LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT)
                    "shortcut from " + req.shortcutInfo?.`package`
                else "widget")
        )
        if (req != null && req.isValid) {
            when (req.requestType) {
                LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT -> {
                    val s = req.shortcutInfo
                    if (s != null && runCatching { req.accept() }.getOrDefault(false)) {
                        val key = Pins.remember(this, s)
                        Store.update { KueCard.addNew(it, key) }
                        val where = KueCard.whereIs(key)
                        Report.note("shortcut added: " + s.`package` + ", " + where)
                        Toast.makeText(
                                this,
                                (s.shortLabel ?: "Shortcut").toString() + " is " + where,
                                Toast.LENGTH_LONG,
                            )
                            .show()
                    }
                }
                LauncherApps.PinItemRequest.REQUEST_TYPE_APPWIDGET -> {
                    val info = req.getAppWidgetProviderInfo(this)
                    val id = runCatching { Widgets.host.allocateAppWidgetId() }.getOrNull()
                    if (info != null && id != null) {
                        val ok = runCatching {
                            req.accept(Bundle().apply { putInt(AppWidgetManager.EXTRA_APPWIDGET_ID, id) })
                        }
                            .getOrDefault(false)
                        if (ok) {
                            val tall = Widgets.startHeight(this, info)
                            Store.update { l ->
                                (Store.grid?.let { l.makeRoom(Nav.page, tall, it) } ?: l).addWidget(
                                    WidgetSlot(id, tall, 100, Nav.page)
                                )
                            }
                            Widgets.fitPending += id
                            Toast.makeText(this, "Widget added to your KuePhone home screen", Toast.LENGTH_SHORT).show()
                        } else Widgets.delete(id)
                    }
                }
            }
        }
        finish()
    }
}
