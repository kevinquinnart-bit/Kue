// v2026.12.31
package kue.base

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.StatusBarNotification
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.util.concurrent.CopyOnWriteArrayList
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState
import platform.UserNotifications.UNAuthorizationOptionAlert
import platform.UserNotifications.UNAuthorizationOptionBadge
import platform.UserNotifications.UNAuthorizationOptionSound
import platform.UserNotifications.UNAuthorizationStatusAuthorized
import platform.UserNotifications.UNAuthorizationStatusDenied
import platform.UserNotifications.UNAuthorizationStatusEphemeral
import platform.UserNotifications.UNAuthorizationStatusProvisional
import platform.UserNotifications.UNMutableNotificationContent
import platform.UserNotifications.UNNotification
import platform.UserNotifications.UNNotificationAction
import platform.UserNotifications.UNNotificationActionOptionForeground
import platform.UserNotifications.UNNotificationCategory
import platform.UserNotifications.UNNotificationPresentationOptionBanner
import platform.UserNotifications.UNNotificationPresentationOptionList
import platform.UserNotifications.UNNotificationPresentationOptionSound
import platform.UserNotifications.UNNotificationPresentationOptions
import platform.UserNotifications.UNNotificationRequest
import platform.UserNotifications.UNNotificationResponse
import platform.UserNotifications.UNNotificationSound
import platform.UserNotifications.UNTimeIntervalNotificationTrigger
import platform.UserNotifications.UNUserNotificationCenter
import platform.UserNotifications.UNUserNotificationCenterDelegateProtocol
import platform.darwin.NSObject

/** Notices on an iPhone: shown now, or handed to the phone ahead of time to show with the app closed. */
object Notices {
    private val centre
        get() = UNUserNotificationCenter.currentNotificationCenter()

    private val prefs
        get() = Phone.app.getSharedPreferences("kue-notices", Context.MODE_PRIVATE)

    private val kept = LinkedHashMap<String, NotificationChannel>()
    private val up = CopyOnWriteArrayList<StatusBarNotification>()

    /** The phone answers in its own time, so the last answer is kept for the next start. */
    var allowed: Boolean = false
        private set

    var refused: Boolean = false
        private set

    /** Names of planned notices that aren't shown while the app is open, as it does by itself what they ask for. */
    val hushed = HashSet<String>()

    /**
     * A kind of notice with a sound of its own: the kind, and a file of up to 30 seconds in the app's Library/Sounds.
     */
    val sounds = HashMap<String, String>()

    /** What is done once the phone's owner says yes: whatever was planned before that was turned away. */
    val welcomed = ArrayList<() -> Unit>()

    fun start() {
        allowed = prefs.getBoolean("allowed", false)
        centre.delegate = taps
        tell(prefs.getStringSet("buttons", emptySet()).orEmpty())
        look {}
    }

    fun look(then: () -> Unit) {
        centre.getNotificationSettingsWithCompletionHandler { s ->
            val now = s?.authorizationStatus
            refused = now == UNAuthorizationStatusDenied
            val was = allowed
            allowed =
                now == UNAuthorizationStatusAuthorized ||
                    now == UNAuthorizationStatusProvisional ||
                    now == UNAuthorizationStatusEphemeral
            prefs.edit().putBoolean("allowed", allowed).apply()
            if (allowed && !was) Phone.onMain { for (w in welcomed) runCatching { w() } }
            Phone.onMain(then)
        }
    }

    fun ask(done: (Boolean) -> Unit) {
        val what = UNAuthorizationOptionAlert or UNAuthorizationOptionSound or UNAuthorizationOptionBadge
        centre.requestAuthorizationWithOptions(what) { _, _ -> look { done(allowed) } }
    }

    fun keep(channel: NotificationChannel) = synchronized(kept) { if (channel.id !in kept) kept[channel.id] = channel }

    fun drop(id: String) =
        synchronized(kept) {
            kept.remove(id)
            Unit
        }

    fun channel(id: String): NotificationChannel? = synchronized(kept) { kept[id] }

    fun channels(): List<NotificationChannel> = synchronized(kept) { kept.values.toList() }

    fun showing(): Array<StatusBarNotification> = up.toTypedArray()

    private fun name(tag: String?, id: Int) = (tag ?: "") + "#" + id

    private fun content(n: Notification) =
        UNMutableNotificationContent().apply {
            setTitle(n.title)
            setBody(n.text)
            n.subText?.let { setSubtitle(it) }
            n.group?.let { setThreadIdentifier(it) }
            val c = channel(n.channelId)
            val quiet = n.silent || c != null && (c.quiet || c.importance < NotificationManager.IMPORTANCE_DEFAULT)
            if (!quiet)
                setSound(
                    sounds[n.channelId]?.let { UNNotificationSound.soundNamed(it) } ?: UNNotificationSound.defaultSound
                )
            val info = HashMap<Any?, Any?>()
            n.contentIntent?.let { info += pack(it.intent) }
            if (n.actions.isNotEmpty()) {
                setCategoryIdentifier(buttons(n.actions.map { (if (opens(it.actionIntent)) OPENS else "") + it.title }))
                n.actions.forEachIndexed { i, a ->
                    a.actionIntent?.let { info["button.$i"] = pack(it.intent) }
                }
            }
            setUserInfo(info)
        }

    /** Whether a button brings the app up, as anything that opens a page or another app has to. */
    private fun opens(what: PendingIntent?) = what?.how == PendingIntent.Kind.ACTIVITY

    private const val OPENS = "\u2197"

    /** The buttons a notice can have are told to the phone beforehand, by name, and kept for the next start. */
    private fun buttons(titles: List<String>): String {
        val name = titles.joinToString("|")
        val known = prefs.getStringSet("buttons", emptySet()).orEmpty()
        if (name !in known) {
            prefs.edit().putStringSet("buttons", known + name).apply()
            tell(known + name)
        }
        return name
    }

    private fun tell(sets: Set<String>) =
        centre.setNotificationCategories(
            sets
                .map { set ->
                    UNNotificationCategory.categoryWithIdentifier(
                        set,
                        set.split('|').mapIndexed { i, t ->
                            UNNotificationAction.actionWithIdentifier(
                                i.toString(),
                                t.removePrefix(OPENS),
                                if (t.startsWith(OPENS)) UNNotificationActionOptionForeground else 0u,
                            )
                        },
                        emptyList<String>(),
                        0u,
                    )
                }
                .toSet()
        )

    /** What a tap opens, in words and numbers the phone can keep: the address, the action and the plain extras. */
    private fun pack(intent: Intent): Map<Any?, Any?> {
        val out = HashMap<Any?, Any?>()
        intent.kind?.let { out["kind"] = it.simpleName }
        intent.action?.let { out["action"] = it }
        intent.data?.let { out["data"] = it.toString() }
        intent.type?.let { out["type"] = it }
        for (k in intent.extras?.keySet().orEmpty()) {
            when (val v = intent.extras?.get(k)) {
                is String -> out["s.$k"] = v
                is Int -> out["i.$k"] = v.toString()
                is Long -> out["l.$k"] = v.toString()
                is Boolean -> out["b.$k"] = v.toString()
            }
        }
        return out
    }

    private fun unpack(info: Map<Any?, *>): Intent {
        val out =
            Intent(info["action"] as? String ?: Intent.ACTION_MAIN, (info["data"] as? String)?.let { Uri.parse(it) })
        out.type = info["type"] as? String
        for ((k, v) in info) {
            val key = k as? String ?: continue
            val name = key.drop(2)
            when {
                key.startsWith("s.") -> out.putExtra(name, v as String)
                key.startsWith("i.") -> out.putExtra(name, (v as String).toInt())
                key.startsWith("l.") -> out.putExtra(name, (v as String).toLong())
                key.startsWith("b.") -> out.putExtra(name, v == "true")
            }
        }
        return out
    }

    fun show(tag: String?, id: Int, n: Notification) {
        // What is only going on (a download, a player) is on the app's own page here, not among the notices.
        if (n.ongoing) return
        val again = up.any { it.id == id && it.tag == tag }
        up.removeAll { it.id == id && it.tag == tag }
        up += StatusBarNotification(id, tag, n)
        if (again && n.onlyOnce) n.silent = true
        centre.addNotificationRequest(
            UNNotificationRequest.requestWithIdentifier(name(tag, id), content(n), null),
            null,
        )
    }

    /** What was planned before the phone's owner had said yes or no, waiting for the answer. */
    private val waiting = LinkedHashMap<String, Pair<Long, Notification>>()
    private var asking = false

    /**
     * Has the iPhone ask, once, whether the app may send notices, when it never has. It is done as there is first
     * something to tell, with the app in front, so the question comes when it is plain what it is for.
     */
    fun wish(then: () -> Unit = {}) = Phone.onMain {
        val front = UIApplication.sharedApplication.applicationState == UIApplicationState.UIApplicationStateActive
        if (allowed || refused || asking || !front) return@onMain
        asking = true
        ask { yes ->
            asking = false
            if (yes) then()
        }
    }

    private fun later(name: String, at: Long, n: Notification) = Phone.onMain {
        waiting[name] = at to n
        wish {
            val held = waiting.toList()
            waiting.clear()
            for ((called, what) in held) plan(called, what.first, what.second)
        }
    }

    /**
     * A notice for later, shown by the phone itself at [at] (thousandths of a second since 1970), the app open or not.
     */
    fun plan(name: String, at: Long, n: Notification) {
        if (!allowed && !refused) return later(name, at, n)
        val wait = (at - nowMillis()) / 1000.0
        if (wait <= 0) return
        val when_ = UNTimeIntervalNotificationTrigger.triggerWithTimeInterval(wait, false)
        centre.addNotificationRequest(
            UNNotificationRequest.requestWithIdentifier("plan.$name", content(n), when_),
            null,
        )
    }

    /** How many times each kind has been planned afresh. */
    private val turns = HashMap<String, Int>()

    /**
     * Takes back every notice planned under names that start with [start], none already shown, and [then] plans them
     * afresh. Asked again before that was done, only the last asked is: else what the first planned would be left over.
     */
    fun unplan(start: String, then: () -> Unit = {}) {
        val turn = synchronized(turns) { ((turns[start] ?: 0) + 1).also { turns[start] = it } }
        Phone.onMain { for (name in waiting.keys.filter { it.startsWith(start) }) waiting.remove(name) }
        centre.getPendingNotificationRequestsWithCompletionHandler { all ->
            val gone =
                all.orEmpty()
                    .mapNotNull { (it as? UNNotificationRequest)?.identifier }
                    .filter { it.startsWith("plan.$start") }
            if (gone.isNotEmpty()) centre.removePendingNotificationRequestsWithIdentifiers(gone)
            Phone.onMain { if (synchronized(turns) { turns[start] } == turn) then() }
        }
    }

    fun planned(then: (List<String>) -> Unit) = centre.getPendingNotificationRequestsWithCompletionHandler { all ->
        then(all.orEmpty().mapNotNull { (it as? UNNotificationRequest)?.identifier })
    }

    fun hide(tag: String?, id: Int) {
        up.removeAll { it.id == id && it.tag == tag }
        val one = listOf(name(tag, id))
        centre.removeDeliveredNotificationsWithIdentifiers(one)
        centre.removePendingNotificationRequestsWithIdentifiers(one)
    }

    fun hideAll() {
        up.clear()
        centre.removeAllDeliveredNotifications()
    }

    private val taps = Taps()

    private class Taps : NSObject(), UNUserNotificationCenterDelegateProtocol {
        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            willPresentNotification: UNNotification,
            withCompletionHandler: (UNNotificationPresentationOptions) -> Unit,
        ) {
            val name = willPresentNotification.request.identifier
            if (hushed.any { name.startsWith("plan.$it") }) return withCompletionHandler(0u)
            withCompletionHandler(
                UNNotificationPresentationOptionBanner or
                    UNNotificationPresentationOptionList or
                    UNNotificationPresentationOptionSound
            )
        }

        override fun userNotificationCenter(
            center: UNUserNotificationCenter,
            didReceiveNotificationResponse: UNNotificationResponse,
            withCompletionHandler: () -> Unit,
        ) {
            val request = didReceiveNotificationResponse.notification.request
            val name = request.identifier
            val shown = up.firstOrNull { name(it.tag, it.id) == name }?.notification
            val held = shown?.contentIntent
            val button = didReceiveNotificationResponse.actionIdentifier
            if (button.toIntOrNull() != null) {
                val info = request.content.userInfo["button.$button"] as? Map<Any?, *>
                val kind = Kinds.receivers.keys.firstOrNull { it.simpleName == info?.get("kind") }
                val act = shown?.actions?.getOrNull(button.toInt())?.actionIntent
                if (info != null && kind != null) Kinds.receivers[kind]?.invoke()?.onReceive(Phone.app, unpack(info))
                else if (act != null) act.send()
                // One planned ahead: all that is left of what it opens is what the phone kept.
                else if (info != null) unpack(info).let { if (it.data == null) Doors.hand(it) else runCatching { Doors.open(Phone.app, it) } }
                up.removeAll { name(it.tag, it.id) == name }
                return withCompletionHandler()
            }
            up.removeAll { name(it.tag, it.id) == name }
            if (held != null && held.how != PendingIntent.Kind.ACTIVITY) held.send()
            else Doors.hand(held?.intent ?: unpack(request.content.userInfo))
            withCompletionHandler()
        }
    }
}
