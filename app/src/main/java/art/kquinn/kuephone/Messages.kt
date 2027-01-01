// v2027.1.1.1
package art.kquinn.kuephone

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Telephony
import android.service.notification.StatusBarNotification
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat

/**
 * Messages waiting on the phone, to be read out and answered. Taken from the notifications of texting apps, WhatsApp
 * among them, once the person has allowed notification access. Nothing is kept: they are gone from here when their
 * notification goes.
 */
object Messages {
    /** One conversation's waiting messages, oldest first. */
    data class Waiting(
        val key: String,
        val pkg: String,
        val from: String,
        val group: String?,
        val lines: List<Pair<String, String>>,
        val time: Long,
        val answer: Answer?,
    )

    /** The app's own way to answer from its notification. */
    class Answer(private val intent: PendingIntent, private val inputs: Array<RemoteInput>, private val key: String) {
        fun send(context: Context, words: String): Boolean = runCatching {
            val i = Intent().addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            RemoteInput.addResultsToIntent(inputs, i, Bundle().apply { putCharSequence(key, words) })
            intent.send(context, 0, i)
        }
            .onFailure { Report.note("answer: " + it.message) }
            .isSuccess
    }

    var waiting by mutableStateOf<List<Waiting>>(emptyList())
        internal set

    /** The notification [m] is in; an app's only one for them all has a line in it for each. */
    internal fun notice(m: Waiting): String = m.key.removeSuffix("|" + m.from)

    /** Dealt with here: its notification goes from the phone, and Voice doesn't offer it again. */
    fun clear(context: Context, m: Waiting) {
        wasHeard(listOf(m))
        if (m.pkg == TEXT) texts = texts - m else Dots.clear(notice(m))
        if (m.pkg == TEXT || m.pkg == sms(context)) Phone.clearedTexts(System.currentTimeMillis())
    }

    /** Unread texts of the last day with no notification, where KuePhone may read texts; looked up as Voice begins. */
    var texts by mutableStateOf<List<Waiting>>(emptyList())
        internal set

    /** What of each conversation Voice has read out, or offered and been told no. */
    private var heard by mutableStateOf<Map<String, List<Pair<String, String>>>>(emptyMap())

    /** All there is to read out. A text with a notification is there once. */
    val all: List<Waiting>
        get() = (waiting + texts.filter { t -> waiting.none { it.from == t.from } }).sortedBy { it.time }

    /** What Voice has not offered yet, each with only what is new in it. */
    fun unheard(): List<Waiting> = all.mapNotNull { w ->
        added(heard[w.key], w.lines).takeIf { it.isNotEmpty() }?.let { w.copy(lines = it) }
    }

    fun wasHeard(list: List<Waiting>) {
        val now = all.associate { it.key to it.lines }
        heard = heard.filterKeys { it in now } + list.mapNotNull { w -> now[w.key]?.let { w.key to it } }
    }

    /** What became of each messaging app's notifications at the last look, for the problem report. */
    private var took = ""

    fun report(context: Context): String =
        "Messages: " +
            (if (!Dots.allowed(context)) "no notification access"
            else if (Dots.connected) "listening" else "not connected") +
            ", " +
            waiting.size +
            " waiting, " +
            unheard().size +
            " not read out" +
            took.ifEmpty { "; none from messaging apps" }

    /** In place of an app for a text found in the phone's own store of them. */
    const val TEXT = "sms"

    private val APPS =
        setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.facebook.orca",
            "org.telegram.messenger",
            "org.thoughtcrime.securesms",
            "com.viber.voip",
            "com.google.android.apps.messaging",
            "com.samsung.android.messaging",
            "com.android.mms",
        )

    private fun sms(context: Context): String? = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()

    private fun summary(sbn: StatusBarNotification): Boolean =
        sbn.notification.flags and Notification.FLAG_GROUP_SUMMARY != 0

    /** One locked in KuePhone isn't read out to whoever is there. */
    private fun locked(pkg: String): Boolean = Phone.locked.any { Apps.byKey[it]?.pkg == pkg }

    /**
     * From an app that has only its one notification for them all ("2 messages from 2 chats"): each line of it, a name
     * and what they said. It can't be answered from there.
     */
    fun inAll(sbn: StatusBarNotification): List<Waiting> {
        if (sbn.isOngoing || locked(sbn.packageName)) return emptyList()
        val x = sbn.notification.extras ?: return emptyList()
        val lines =
            x.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty().mapNotNull { l ->
                val s = l.toString()
                val at = s.indexOf(": ")
                if (at < 1 || at + 2 >= s.length) null else s.take(at).trim() to s.drop(at + 2).trim()
            }
        return lines
            .groupBy { it.first }
            .map { (from, said) ->
                Waiting(sbn.key + "|" + from, sbn.packageName, from, null, said.takeLast(6), sbn.postTime, null)
            }
    }

    /** The waiting messages in one notification, or null when it isn't one of messages. */
    fun of(context: Context, sbn: StatusBarNotification): Waiting? {
        val n = sbn.notification
        if (sbn.isOngoing || summary(sbn)) return null
        val sms = sms(context)
        val style = runCatching {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        }
            .getOrNull()
        if (n.category == Notification.CATEGORY_MISSED_CALL || n.category == Notification.CATEGORY_CALL) return null
        if (sbn.packageName !in APPS && sbn.packageName != sms) return null
        if (locked(sbn.packageName)) return null
        val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val own = style?.user?.name?.toString()
        // Some give nobody's name with anything said: then all of it is from who the notification is from.
        val named = style?.messages.orEmpty().any { m -> m.person?.name.let { it != null && it.toString() != own } }
        // The last word is the person's own: it has been answered.
        if (named && style?.messages?.last()?.person?.name.let { it == null || it.toString() == own }) return null
        val group = style?.takeIf { it.isGroupConversation }?.conversationTitle?.toString()
        val lines =
            style
                ?.messages
                .orEmpty()
                .filter { named }
                .mapNotNull { m ->
                    // The person's own answers are in there too, from nobody.
                    val by = m.person?.name?.toString() ?: return@mapNotNull null
                    if (by == own) return@mapNotNull null
                    by to
                        (m.text?.toString()?.takeIf { it.isNotBlank() }
                            ?: if (m.dataMimeType?.startsWith("image") == true) "A picture" else return@mapNotNull null)
                }
                .ifEmpty {
                    if (named) return null
                    val text =
                        (n.extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                                ?: n.extras?.getCharSequence(Notification.EXTRA_TEXT))
                            ?.toString()
                            .orEmpty()
                    if (title.isBlank() || text.isBlank()) return null
                    listOf(title to text)
                }
        val answer =
            n.actions.orEmpty().firstNotNullOfOrNull { a ->
                val r = a.remoteInputs?.firstOrNull { it.allowFreeFormInput } ?: return@firstNotNullOfOrNull null
                Answer(a.actionIntent, a.remoteInputs, r.resultKey)
            }
        return Waiting(
            sbn.key,
            sbn.packageName,
            lines.last().first,
            group,
            lines.takeLast(6),
            style?.messages?.lastOrNull()?.timestamp ?: sbn.postTime,
            answer,
        )
    }

    /** The newest of each conversation already told of, so it is read out once. */
    private val told = HashMap<String, List<Pair<String, String>>>()

    fun look(context: Context, list: List<StatusBarNotification>) {
        val each = list.associateWith { runCatching { of(context, it) }.getOrNull() }
        val sms = sms(context)
        val ours = list.filter { it.packageName in APPS || it.packageName == sms }
        val alone = ours.filter { s -> summary(s) && ours.none { it.packageName == s.packageName && !summary(it) } }
        waiting = (each.values.filterNotNull() + alone.flatMap { inAll(it) }).sortedBy { it.time }
        told.keys.retainAll(waiting.map { it.key }.toSet())
        took =
            ours
                .groupBy { it.packageName }
                .map { (pkg, l) ->
                    "; $pkg " +
                        l.size +
                        ", taken " +
                        waiting.count { it.pkg == pkg } +
                        (if (locked(pkg)) ", locked in KuePhone" else "")
                }
                .joinToString("")
    }

    /** What was there before KuePhone looked isn't new. */
    fun seen() {
        for (w in waiting) told[w.key] = w.lines
    }

    /** One just come in, with only the messages not told of yet; null when there is nothing new in it. */
    fun fresh(key: String): Waiting? {
        val w = waiting.firstOrNull { it.key == key } ?: return null
        val was = told[key]
        told[key] = w.lines
        val new = added(was, w.lines)
        return if (new.isEmpty()) null else w.copy(lines = new)
    }

    /** What [now] has after the last of what there [was]; all of it when nothing of that is left. */
    internal fun added(was: List<Pair<String, String>>?, now: List<Pair<String, String>>): List<Pair<String, String>> {
        if (was.isNullOrEmpty()) return now
        for (n in now.indices.reversed()) {
            val some = now.subList(0, n + 1)
            if (
                some.size <= was.size && was.takeLast(some.size) == some ||
                    some.size > was.size && some.takeLast(was.size) == was
            )
                return now.drop(n + 1)
        }
        return now
    }

    /** What is read out: who it is from, and what they said. */
    fun spoken(w: Waiting): String {
        val head = (if (w.group != null) "In " + w.group + ". " else "")
        val out = StringBuilder(head)
        var last = ""
        for ((by, text) in w.lines) {
            if (by != last) out.append(by).append(" says: ")
            last = by
            out.append(VoiceWords.aloud(text).let { if (it.lastOrNull()?.isLetterOrDigit() == true) "$it." else it })
                .append(' ')
        }
        return out.toString().trim()
    }
}
