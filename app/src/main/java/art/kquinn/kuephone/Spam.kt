// v2026.12.24
package art.kquinn.kuephone

import android.app.Activity
import android.app.role.RoleManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.BlockedNumberContract
import android.provider.CallLog
import android.provider.ContactsContract
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.Connection
import android.telecom.TelecomManager
import android.telephony.PhoneNumberUtils
import android.telephony.TelephonyManager
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.util.Locale
import kotlin.concurrent.thread

/**
 * Unwanted calls. Each call from somebody who isn't in the contacts is judged on this phone, in the moment before it
 * rings: by whether the number is real, by what the network says of it, and by how it has gone with that number before.
 * Nothing is sent anywhere, and there is no shared list behind it. A second call from the same number within three
 * minutes always rings, as does every call soon after a call to 999.
 */
object Spam {
    /** What is done with a call: rung as usual, rung with a warning, left silent (it is in the recents), or refused. */
    enum class Act(val word: String) {
        ALLOW("Ring"),
        WARN("Ring, with a warning"),
        SILENCE("Don't ring"),
        BLOCK("Block"),
    }

    /**
     * What is known of a caller. [talked]: the longest call with them, in seconds; [ignored] and [refused]: how often.
     */
    data class Facts(
        val number: String? = null,
        val home: String = "44",
        val own: String? = null,
        val contact: Boolean = false,
        val trusted: Boolean = false,
        val blocked: Boolean = false,
        val rung: Boolean = false,
        val talked: Long = 0,
        val ignored: Int = 0,
        val refused: Int = 0,
        val faked: Boolean = false,
        val again: Boolean = false,
        val calm: Boolean = false,
    )

    /** How likely it is to be unwanted, 0 to 100, and why in a few words. */
    data class Verdict(val score: Int, val why: String) {
        val likely: Boolean
            get() = score >= LIKELY
    }

    private const val LIKELY = 50

    fun judge(f: Facts): Verdict {
        if (f.blocked) return Verdict(100, "You blocked this number")
        if (f.contact || f.trusted || f.rung || f.talked >= 60 || f.calm) return Verdict(0, "")
        if (f.number.isNullOrBlank()) return Verdict(LIKELY, "Number hidden")
        val signs = ArrayList<Pair<Int, String>>()
        val n = f.number
        if (f.faked) signs += 45 to "The number may be faked"
        if (n.startsWith("+44")) ukWrong(n)?.let { signs += it }
        if (n.startsWith("+") && !n.startsWith("+" + f.home)) signs += 30 to "From abroad"
        if (
            f.own != null &&
                f.own != n &&
                n.length > 9 &&
                f.own.length == n.length &&
                f.own.dropLast(4) == n.dropLast(4)
        )
            signs += 35 to "Made to look like your own number"
        if (f.refused >= 2) signs += 45 to "You turned it down before"
        if (f.ignored >= 3) signs += 30 to "It keeps ringing and is never answered"
        if (signs.isEmpty()) return Verdict(10, "")
        // The strongest sign, and a little for each of the others.
        val top = signs.maxByOrNull { it.first }!!
        return Verdict((top.first + (signs.size - 1) * 15).coerceAtMost(95), top.second)
    }

    /** What is wrong with a British number, or null: one no telephone can have, or one that costs to ring back. */
    private fun ukWrong(n: String): Pair<Int, String>? {
        val rest = n.removePrefix("+44")
        return when {
            rest.length !in 9..10 || rest.first() in "046" -> 60 to "Not a real number"
            rest.startsWith("9") || rest.startsWith("70") -> 55 to "Costs a lot to ring back"
            else -> null
        }
    }

    // What is set

    private fun prefs(context: Context) = context.getSharedPreferences("spam", Context.MODE_PRIVATE)

    data class Rules(
        val on: Boolean = true,
        val likely: Act = Act.WARN,
        val hidden: Act = Act.WARN,
        val strangers: Act = Act.ALLOW,
    )

    fun rules(context: Context): Rules =
        prefs(context).let { p ->
            fun act(k: String, d: Act) = Act.entries.getOrElse(p.getInt(k, d.ordinal)) { d }
            Rules(
                p.getBoolean("on", true),
                act("likely", Act.WARN),
                act("hidden", Act.WARN),
                act("strangers", Act.ALLOW),
            )
        }

    fun keep(context: Context, r: Rules) =
        prefs(context)
            .edit()
            .putBoolean("on", r.on)
            .putInt("likely", r.likely.ordinal)
            .putInt("hidden", r.hidden.ordinal)
            .putInt("strangers", r.strangers.ordinal)
            .apply()

    /** What to do with a call that was judged [v] from [f]. */
    fun decide(f: Facts, v: Verdict, r: Rules): Act =
        when {
            f.blocked -> Act.BLOCK
            !r.on || v.score == 0 -> Act.ALLOW
            else -> {
                val act =
                    if (f.number.isNullOrBlank()) r.hidden
                    else if (v.likely) maxOf(r.likely, r.strangers) else r.strangers
                // Somebody who rings straight back may really need to get through.
                if (f.again && act.ordinal > Act.WARN.ordinal && !f.number.isNullOrBlank()) Act.WARN else act
            }
        }

    // Numbers

    fun country(context: Context): String = runCatching {
        context.getSystemService(TelephonyManager::class.java).let { it.simCountryIso.ifEmpty { it.networkCountryIso } }
    }
        .getOrDefault("")
        .uppercase(Locale.UK)
        .ifEmpty { "GB" }

    /** [number] the same way every time, with its country in front when it can be worked out. */
    fun full(context: Context, number: String?): String? {
        val n = number?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return runCatching { PhoneNumberUtils.formatNumberToE164(n, country(context)) }.getOrNull()
            ?: PhoneNumberUtils.normalizeNumber(n).ifEmpty { n }
    }

    private fun code(iso: String): String =
        mapOf(
            "GB" to "44",
            "IE" to "353",
            "US" to "1",
            "CA" to "1",
            "AU" to "61",
            "NZ" to "64",
            "FR" to "33",
            "DE" to "49",
            "ES" to "34",
            "IT" to "39",
            "NL" to "31",
            "BE" to "32",
            "PT" to "351",
            "PL" to "48",
            "IN" to "91",
            "ZA" to "27",
        )[iso] ?: ""

    // Blocked and trusted

    /** Changed whenever either list is, so what shows them is drawn again. */
    var changes by mutableStateOf(0)
        private set

    private fun list(context: Context, key: String): Set<String> =
        prefs(context).getStringSet(key, emptySet()).orEmpty()

    fun blocked(context: Context): Set<String> = list(context, "blocked")

    fun isBlocked(context: Context, number: String?): Boolean =
        full(context, number)?.let { n ->
            n in blocked(context) ||
                runCatching {
                        BlockedNumberContract.canCurrentUserBlockNumbers(context) &&
                            BlockedNumberContract.isBlocked(context, n)
                    }
                    .getOrDefault(false)
        } == true

    /** [number] blocked, or not any more: here, and in the phone's own list when KuePhone may write to it. */
    fun block(context: Context, number: String, on: Boolean) {
        val n = full(context, number) ?: return
        prefs(context)
            .edit()
            .putStringSet("blocked", if (on) blocked(context) + n else blocked(context) - n)
            .putStringSet("trusted", if (on) list(context, "trusted") - n else list(context, "trusted"))
            .apply()
        thread {
            runCatching {
                if (on)
                    context.contentResolver.insert(
                        BlockedNumberContract.BlockedNumbers.CONTENT_URI,
                        ContentValues().apply {
                            put(BlockedNumberContract.BlockedNumbers.COLUMN_ORIGINAL_NUMBER, n)
                        },
                    )
                else BlockedNumberContract.unblock(context, n)
            }
        }
        changes++
    }

    /** [number] is all right: it always rings. */
    fun trust(context: Context, number: String) {
        val n = full(context, number) ?: return
        if (isBlocked(context, number)) block(context, number, false)
        prefs(context).edit().putStringSet("trusted", list(context, "trusted") + n).apply()
        changes++
    }

    // What is known of a number

    /** Everything known of [number]. Not on the main thread. */
    fun facts(
        context: Context,
        number: String?,
        faked: Boolean = false,
        now: Long = System.currentTimeMillis(),
    ): Facts {
        val n = full(context, number)
        val iso = country(context)
        var f =
            Facts(
                number = n,
                home = code(iso).ifEmpty { n?.drop(1)?.take(2) ?: "" },
                faked = faked,
                calm = now - prefs(context).getLong("emergency", 0) < 24 * 3_600_000L || Sos.talk != null,
            )
        if (n == null) return f
        val name = nameOf(context, n)
        f = f.copy(contact = name != null, trusted = n in list(context, "trusted"), blocked = isBlocked(context, n))
        if (f.contact || f.blocked) return f
        runCatching {
            context.contentResolver
                .query(
                    Uri.withAppendedPath(CallLog.Calls.CONTENT_FILTER_URI, Uri.encode(n)),
                    arrayOf(CallLog.Calls.TYPE, CallLog.Calls.DURATION, CallLog.Calls.DATE),
                    null,
                    null,
                    CallLog.Calls.DATE + " DESC",
                )
                ?.use { c ->
                    var rung = false
                    var talked = 0L
                    var ignored = 0
                    var refused = 0
                    var again = false
                    while (c.moveToNext()) {
                        if (now - c.getLong(2) < 180_000) again = true
                        when (c.getInt(0)) {
                            CallLog.Calls.OUTGOING_TYPE -> rung = true
                            CallLog.Calls.INCOMING_TYPE -> talked = maxOf(talked, c.getLong(1))
                            CallLog.Calls.MISSED_TYPE -> ignored++
                            CallLog.Calls.REJECTED_TYPE -> refused++
                        }
                    }
                    f = f.copy(rung = rung, talked = talked, ignored = ignored, refused = refused, again = again)
                }
        }
        return f
    }

    /** Who has [number] in the contacts, or null. Not on the main thread. */
    fun nameOf(context: Context, number: String): String? = look(context, number)?.second

    /** The contact with [number] (its id and name), or null. Not on the main thread. */
    fun look(context: Context, number: String): Pair<Long, String>? = runCatching {
        if (!Contacts.allowed(context)) return null
        context.contentResolver
            .query(
                Uri.withAppendedPath(
                    ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                    Uri.encode(number),
                ),
                arrayOf(
                    ContactsContract.PhoneLookup.CONTACT_ID,
                    ContactsContract.PhoneLookup.DISPLAY_NAME,
                ),
                null,
                null,
                null,
            )
            ?.use { c -> if (c.moveToFirst()) c.getLong(0) to (c.getString(1) ?: return null) else null }
    }
        .getOrNull()

    /** An emergency number has been rung: every call gets through for a day. */
    fun emergency(context: Context) = prefs(context).edit().putLong("emergency", System.currentTimeMillis()).apply()

    /** The last call judged, for the call's own screen. */
    @Volatile var last: Pair<String?, Verdict>? = null

    // Switching it on

    /** Whether Android asks KuePhone about each call: it is the phone's calling app, or its call filter. */
    fun working(context: Context): Boolean =
        Dialler.main(context) ||
            Build.VERSION.SDK_INT >= 29 &&
                runCatching {
                        context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
                    }
                    .getOrDefault(false)

    /** Android's own question, whether KuePhone may filter calls. */
    fun ask(context: Context) {
        if (Build.VERSION.SDK_INT < 29) {
            Dialler.become(context)
            return
        }
        val i =
            runCatching {
                context
                    .getSystemService(RoleManager::class.java)
                    .createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
            }
                .getOrNull() ?: return
        runCatching { (context as? Activity)?.startActivityForResult(i, Dialler.ROLE) ?: context.startActivity(i) }
            .onFailure { Report.note("call filter: " + it.message) }
    }

    @Composable
    fun Settings() {
        val context = LocalContext.current
        var r by remember { mutableStateOf(rules(context)) }
        fun set(n: Rules) {
            r = n
            keep(context, n)
        }
        val works = remember(Nav.resumes, Dialler.seen) { working(context) }
        val acts = Act.entries.map { it.word }
        if (!works)
            Sheets.LinkRow("Switch on", picture = { KueSettings.Icon(SHIELD, 24.dp, K.Accent) }) { ask(context) }
        KueSettings.Toggle(
            "Check unknown callers",
            if (works) "Contacts always ring." else "Works once it is switched on, above.",
            r.on,
            K.look,
        ) {
            set(r.copy(on = it))
        }
        if (r.on) {
            KueSettings.Choices("Likely spam", acts, r.likely.ordinal, K.look) { set(r.copy(likely = Act.entries[it])) }
            KueSettings.Choices("Hidden numbers", acts, r.hidden.ordinal, K.look) {
                set(r.copy(hidden = Act.entries[it]))
            }
            KueSettings.Choices("Anyone not in contacts", acts, r.strangers.ordinal, K.look) {
                set(r.copy(strangers = Act.entries[it]))
            }
        }
        val all = remember(changes) { blocked(context).sorted() }
        if (all.isNotEmpty()) KueSettings.GroupLabel("Blocked", K.look, Modifier.padding(top = 12.dp))
        for (n in all) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Words(Dialler.shown(context, n), 15, K.Ink, modifier = Modifier.weight(1f))
            Button("Unblock") { block(context, n, false) }
        }
    }

    const val SHIELD = "M12 3l7.5 3v5.5c0 4.7-3 8-7.5 9.5-4.5-1.5-7.5-4.8-7.5-9.5V6zM8.8 12l2.3 2.3 4.1-4.3"
}

/** Android asks this of each call from somebody not in the contacts, before it rings. */
class SpamCheck : CallScreeningService() {
    override fun onScreenCall(d: Call.Details) {
        if (Build.VERSION.SDK_INT >= 29 && d.callDirection != Call.Details.DIRECTION_INCOMING) {
            respondToCall(d, CallResponse.Builder().build())
            return
        }
        thread {
            val answer = CallResponse.Builder()
            runCatching {
                val hidden =
                    d.handlePresentation == TelecomManager.PRESENTATION_RESTRICTED ||
                        d.handlePresentation == TelecomManager.PRESENTATION_UNKNOWN
                val number = if (hidden) null else d.handle?.schemeSpecificPart
                val faked =
                    Build.VERSION.SDK_INT >= 30 &&
                        d.callerNumberVerificationStatus == Connection.VERIFICATION_STATUS_FAILED
                val f = Spam.facts(this, number, faked)
                val v = Spam.judge(f)
                Spam.last = number to v
                when (Spam.decide(f, v, Spam.rules(this))) {
                    Spam.Act.ALLOW,
                    Spam.Act.WARN -> {}
                    Spam.Act.SILENCE -> if (Build.VERSION.SDK_INT >= 29) answer.setSilenceCall(true)
                    Spam.Act.BLOCK -> answer.setDisallowCall(true).setRejectCall(true).setSkipNotification(true)
                }
            }
                .onFailure { Report.note("call check: " + it.message) }
            runCatching { respondToCall(d, answer.build()) }
        }
    }
}
