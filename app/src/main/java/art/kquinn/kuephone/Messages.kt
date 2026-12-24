// v2026.12.24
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

    /** The waiting messages in one notification, or null when it isn't one of messages. */
    fun of(context: Context, sbn: StatusBarNotification): Waiting? {
        val n = sbn.notification
        if (sbn.isOngoing || n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return null
        val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val style = runCatching {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(n)
        }
            .getOrNull()
        if (n.category == Notification.CATEGORY_MISSED_CALL || n.category == Notification.CATEGORY_CALL) return null
        if (sbn.packageName !in APPS && sbn.packageName != sms) return null
        // One locked in KuePhone isn't read out to whoever is there.
        if (Phone.locked.any { Apps.byKey[it]?.pkg == sbn.packageName }) return null
        val title = n.extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val group = style?.takeIf { it.isGroupConversation }?.conversationTitle?.toString()
        val lines =
            style
                ?.messages
                .orEmpty()
                .mapNotNull { m ->
                    // The person's own answers are in there too, from nobody.
                    val by = m.person?.name?.toString() ?: return@mapNotNull null
                    if (by == style?.user?.name?.toString()) return@mapNotNull null
                    by to
                        (m.text?.toString()?.takeIf { it.isNotBlank() }
                            ?: if (m.dataMimeType?.startsWith("image") == true) "A picture" else return@mapNotNull null)
                }
                .ifEmpty {
                    if (style != null) return null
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
        waiting = list.mapNotNull { runCatching { of(context, it) }.getOrNull() }.sortedBy { it.time }
        told.keys.retainAll(waiting.map { it.key }.toSet())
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
