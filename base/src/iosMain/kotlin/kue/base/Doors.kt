// v2027.01.01
package kue.base

import android.app.PendingIntent
import android.app.Service
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.Settings
import androidx.activity.result.ActivityResult
import kotlin.reflect.KClass
import kotlinx.cinterop.ObjCSignatureOverride
import platform.Foundation.NSURL
import platform.UIKit.UIActivityItemSourceProtocol
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplicationOpenNotificationSettingsURLString
import platform.UIKit.UIApplicationOpenSettingsURLString
import platform.UIKit.UIDocumentInteractionController
import platform.UIKit.UIDocumentInteractionControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.darwin.NSObject

/**
 * Where an intent goes on an iPhone: another app by its address, the share sheet, the app's settings, or the app
 * itself.
 */
object Doors {
    /** Ways a part of the base adds: the first that says it has taken an intent ends the search. */
    val more = ArrayList<(Intent) -> Boolean>()

    /** Questions answered by a page of the phone: the action, and how it is asked. */
    val asking = HashMap<String?, (Intent, (ActivityResult) -> Unit) -> Unit>()

    /** Whether the iPhone has a passcode, as the part that asks for it knows. */
    var passcode: (() -> Boolean)? = null

    fun open(context: Context, intent: Intent) {
        if (more.any { it(intent) }) return
        val inner = (intent.getParcelableExtra(Intent.EXTRA_INTENT) as? Intent)
        when (intent.action) {
            Intent.ACTION_CHOOSER ->
                if (inner != null) choose(inner) else throw ActivityNotFoundException("nothing to share")
            Intent.ACTION_SEND,
            Intent.ACTION_SEND_MULTIPLE -> choose(intent)
            else ->
                if (intent.kind != null) Phone.onMain { hand(intent) }
                else if (intent.action?.startsWith("android.settings.") == true) settings(intent.action!!)
                else if (intent.action == Intent.ACTION_MAIN && (intent.`package` ?: Phone.id) == Phone.id) Unit
                else to(intent)
        }
    }

    /** The app's own page hears it as if the phone had opened it with this. */
    fun hand(intent: Intent) {
        val a = Phone.activity ?: return
        a.intent = intent
        a.hand(intent)
    }

    private fun settings(which: String) {
        val notices =
            which == Settings.ACTION_APP_NOTIFICATION_SETTINGS || which == Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS
        // Until it has asked, an app has no switch for them in the iPhone's Settings.
        if (notices && !Notices.allowed && !Notices.refused) return Notices.ask {}
        Phone.open(if (notices) UIApplicationOpenNotificationSettingsURLString else UIApplicationOpenSettingsURLString)
    }

    private fun to(intent: Intent) {
        val at = intent.data ?: throw ActivityNotFoundException("No Activity found to handle $intent")
        when (at.scheme) {
            "file",
            "content" -> look(at)
            "geo" -> maps(at)
            "google.navigation" -> guide(at)
            // Google's shop isn't here. What is looked for in it by name is looked for in the App Store.
            "market" -> {
                val name = at.getQueryParameter("q").orEmpty()
                if (at.host != "search" || name.isEmpty()) throw ActivityNotFoundException("no such shop here")
                go(SHOP + Uri.encode(name))
            }
            "itms-apps",
            "tel",
            "mailto",
            "http",
            "https" -> go(at.toString())
            "sms",
            "smsto" -> {
                val words = intent.getStringExtra("sms_body")
                val whom = at.schemeSpecificPart.trimStart('/').substringBefore('?')
                go("sms:$whom" + if (words == null) "" else "&body=" + Uri.encode(words))
            }
            else -> {
                if (!Phone.canOpen(at.toString()))
                    throw ActivityNotFoundException("No Activity found to handle $intent")
                go(at.toString())
            }
        }
    }

    private const val SHOP =
        "itms-apps://search.itunes.apple.com/WebObjects/MZSearch.woa/wa/search?media=software&term="

    private fun go(address: String) {
        if (!Phone.open(address)) throw ActivityNotFoundException("No Activity found to handle $address")
    }

    private fun maps(at: Uri) {
        val where = at.schemeSpecificPart.substringBefore('?')
        val asked = at.toString().substringAfter("q=", "").substringBefore('&')
        go("https://maps.apple.com/?ll=$where" + if (asked.isEmpty()) "" else "&q=$asked")
    }

    /** Google Maps' spoken guidance, in its app when it is there. */
    private fun guide(at: Uri) {
        val said = at.toString()
        val to = said.substringAfter("q=").substringBefore('&')
        val how =
            when (said.substringAfter("mode=", "d").take(1)) {
                "w" -> "walking"
                "b" -> "bicycling"
                else -> "driving"
            }
        go(
            if (Phone.canOpen("comgooglemaps://")) "comgooglemaps://?daddr=$to&directionsmode=$how"
            else "https://www.google.com/maps/dir/?api=1&destination=$to&travelmode=$how&dir_action=navigate"
        )
    }

    private var looking: Any? = null

    /** Shows a file as the iPhone shows files, with its own share button. */
    private fun look(at: Uri) = Phone.onMain {
        val url = Picked.url(at) ?: return@onMain
        val show = UIDocumentInteractionController.interactionControllerWithURL(url)
        val from = Phone.top()
        val said =
            object : NSObject(), UIDocumentInteractionControllerDelegateProtocol {
                override fun documentInteractionControllerViewControllerForPreview(
                    controller: UIDocumentInteractionController
                ): UIViewController = from
            }
        looking = show to said
        show.delegate = said
        if (!show.presentPreviewAnimated(true)) share(listOf(url))
    }

    private fun choose(intent: Intent) {
        val what = ArrayList<Any>()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let { what += if (subject.isEmpty()) it else Headed(it, subject) }
        val files =
            (intent.extras?.get(Intent.EXTRA_STREAM)).let {
                when (it) {
                    is Uri -> listOf(it)
                    is List<*> -> it.filterIsInstance<Uri>()
                    else -> emptyList()
                }
            }
        files.mapNotNullTo(what) { Picked.url(it) }
        if (what.isEmpty() && intent.data != null) return to(Intent(Intent.ACTION_VIEW, intent.data))
        if (what.isEmpty()) throw ActivityNotFoundException("nothing to share")
        share(what)
    }

    /** Words to share with what a mail of them is headed. */
    private class Headed(private val words: String, private val subject: String) :
        NSObject(), UIActivityItemSourceProtocol {
        override fun activityViewControllerPlaceholderItem(activityViewController: UIActivityViewController): Any = words

        @ObjCSignatureOverride
        override fun activityViewController(
            activityViewController: UIActivityViewController,
            itemForActivityType: String?,
        ): Any? = words

        @ObjCSignatureOverride
        override fun activityViewController(
            activityViewController: UIActivityViewController,
            subjectForActivityType: String?,
        ): String = subject
    }

    fun share(what: List<Any>) = Phone.onMain { Phone.present(UIActivityViewController(what, null)) }

    // Services and receivers

    private val running = HashMap<KClass<*>, Service>()
    private val listening = ArrayList<Pair<BroadcastReceiver, IntentFilter>>()

    fun service(context: Context, intent: Intent): ComponentName? {
        val kind = intent.kind?.kotlin ?: return null
        val make = Kinds.services[kind] ?: return null
        Phone.onMain {
            val s = running.getOrPut(kind) { make().also { it.onCreate() } }
            s.onStartCommand(intent, 0, 1)
        }
        return intent.component
    }

    /** The service of this name, started if it isn't running. */
    fun started(name: String): Service? {
        val kind = Kinds.services.keys.firstOrNull { it.qualifiedName == name } ?: return null
        return running.getOrPut(kind) { Kinds.services.getValue(kind)().also { it.onCreate() } }
    }

    fun stop(intent: Intent): Boolean {
        val s = running[intent.kind?.kotlin ?: return false] ?: return false
        stop(s)
        return true
    }

    fun stop(service: Service) = Phone.onMain {
        service.settle()
        running.remove(service::class)?.onDestroy()
    }

    fun broadcast(context: Context, intent: Intent) = Phone.onMain {
        val kind = intent.kind
        if (kind != null) Kinds.receivers[kind.kotlin]?.invoke()?.onReceive(context.applicationContext, intent)
        else
            for ((r, f) in listening.toList()) if (intent.action in f.actions)
                r.onReceive(context.applicationContext, intent)
    }

    fun listen(receiver: BroadcastReceiver?, filter: IntentFilter): Intent? {
        if (receiver != null) listening += receiver to filter
        if (Intent.ACTION_BATTERY_CHANGED !in filter.actions) return null
        if (receiver != null) Battery.watch()
        return Battery.now()
    }

    fun hush(receiver: BroadcastReceiver) {
        listening.removeAll { it.first === receiver }
    }

    fun send(what: PendingIntent) {
        when (what.how) {
            PendingIntent.Kind.ACTIVITY -> Phone.onMain { open(what.context, what.intent) }
            PendingIntent.Kind.BROADCAST -> broadcast(what.context, what.intent)
            PendingIntent.Kind.SERVICE -> service(what.context, what.intent)
        }
    }

    fun url(text: String): NSURL? = NSURL.URLWithString(text)
}
