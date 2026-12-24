// v2026.12.24
package art.kquinn.kuephone

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Ringing people by phone or by another app that makes calls. WhatsApp, Telegram, Signal and Viber put a way to ring
 * each person into the phone's contacts; that is what is used, so nothing is asked of the app itself. The others
 * (Messenger, Meet, Teams) are opened.
 */
object Calls {
    /** The apps that make calls, in the order they are offered. */
    private val CALLERS =
        listOf(
            "com.whatsapp" to "WhatsApp",
            "com.whatsapp.w4b" to "WhatsApp Business",
            "com.facebook.orca" to "Messenger",
            "org.telegram.messenger" to "Telegram",
            "org.thoughtcrime.securesms" to "Signal",
            "com.viber.voip" to "Viber",
            "com.google.android.apps.tachyon" to "Google Meet",
            "com.microsoft.teams" to "Teams",
        )
    const val PHONE = "phone"
    private const val ITEM = "vnd.android.cursor.item/vnd."

    /** The calling apps on this phone. */
    fun apps(): List<AppEntry> = CALLERS.mapNotNull { (pkg, _) ->
        Apps.all.firstOrNull { it.pkg == pkg && !it.otherProfile }
    }

    fun nameOf(by: String): String =
        when (by) {
            "" -> "Ask each time"
            PHONE -> "Phone"
            else -> CALLERS.toMap()[by] ?: by
        }

    /** Which app a contact's entry of kind [mime] makes a voice call with; null when it is for something else. */
    fun callerOf(mime: String): String? {
        if (!mime.startsWith(ITEM)) return null
        val rest = mime.removePrefix(ITEM)
        if ("call" !in rest || "video" in rest) return null
        return CALLERS.map { it.first }.sortedByDescending { it.length }.firstOrNull { rest.startsWith("$it.") }
    }

    /** One way to ring a person: the contact entry [data] of kind [mime], with app [pkg]. */
    data class Way(val data: Long, val person: Long, val name: String, val mime: String, val pkg: String)

    /** Every way to ring people by the apps on this phone, or just [person]'s. Off the main thread. */
    fun ways(context: Context, person: Long? = null): List<Way> = runCatching {
        if (!Contacts.allowed(context)) return emptyList()
        val have = apps().map { it.pkg }
        if (have.isEmpty()) return emptyList()
        val d = ContactsContract.Data.CONTENT_URI
        context.contentResolver
            .query(
                d,
                arrayOf(
                    ContactsContract.Data._ID,
                    ContactsContract.Data.CONTACT_ID,
                    ContactsContract.Data.DISPLAY_NAME_PRIMARY,
                    ContactsContract.Data.MIMETYPE,
                ),
                ContactsContract.Data.MIMETYPE +
                    " LIKE ?" +
                    (if (person != null) " AND " + ContactsContract.Data.CONTACT_ID + " = ?" else ""),
                listOfNotNull("%call%", person?.toString()).toTypedArray(),
                ContactsContract.Data.DISPLAY_NAME_PRIMARY + " COLLATE NOCASE ASC",
            )
            ?.use { c ->
                val out = ArrayList<Way>()
                while (c.moveToNext()) {
                    val mime = c.getString(3) ?: continue
                    val pkg = callerOf(mime)?.takeIf { it in have } ?: continue
                    if (person != null && c.getLong(1) != person) continue
                    out += Way(c.getLong(0), c.getLong(1), c.getString(2) ?: continue, mime, pkg)
                }
                // A person with two numbers has two entries: the first.
                out.distinctBy { it.person to it.pkg }
            } ?: emptyList()
    }
        .onFailure { Report.note("call ways: " + it.message) }
        .getOrDefault(emptyList())

    /** Rings by that app, straight away. */
    fun ring(context: Context, w: Way) {
        val i =
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, w.data), w.mime)
                .setPackage(w.pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val e = apps().firstOrNull { it.pkg == w.pkg }
        val go = {
            runCatching { context.startActivity(i) }
                .onFailure { x ->
                    Report.note("call by " + w.pkg + ": " + x.message)
                    Ui.say(nameOf(w.pkg) + " wouldn't ring from here")
                    if (e != null) Apps.open(context, e.key)
                }
        }
        if (e != null && e.key in Phone.locked) Guard.ask("Open " + e.label) { go() } else go()
    }

    // The Phone button

    /** The Phone button tapped: the phone, or the choice when another app here makes calls too. */
    fun tapped(context: Context, phone: () -> Unit) {
        val by = Phone.callBy
        if (by == PHONE || apps().isEmpty()) phone()
        else if (by.isNotEmpty() && apps().any { it.pkg == by }) by(context, by) else Nav.sheet = Sheet.CallWith(false)
    }

    /** With app [pkg]: the people it can ring, or the app itself when it leaves nobody in the contacts to ring. */
    private fun by(context: Context, pkg: String) {
        if (pkg in DIRECT) {
            Nav.sheet = Sheet.CallPeople(pkg)
            return
        }
        Nav.sheet = null
        apps().firstOrNull { it.pkg == pkg }?.let { Apps.open(context, it.key) }
    }

    /** The choice: made now, or ([always]) what the Phone button does from now on. */
    @Composable
    fun With(always: Boolean) {
        val context = LocalContext.current
        Sheets.Frame(if (always) "Phone button opens" else "Call with", { Sheets.Emblem(PhoneIcons.CALL) }) {
            if (always)
                More.ChoiceRow(
                    "Ask each time",
                    Phone.callBy.isEmpty(),
                    picture = { KueSettings.Icon(PhoneIcons.APPS, 26.dp, K.Accent) },
                ) {
                    Phone.chooseCallBy("")
                    Nav.sheet = null
                }
            More.ChoiceRow(
                "Phone",
                always && Phone.callBy == PHONE,
                picture = { KueSettings.Icon(PhoneIcons.CALL, 28.dp, K.Accent) },
            ) {
                Nav.sheet = null
                if (always) Phone.chooseCallBy(PHONE) else Functions.phone(context)
            }
            for (e in apps()) More.ChoiceRow(
                nameOf(e.pkg),
                always && Phone.callBy == e.pkg,
                picture = { AppIcon(e.key, 32.dp) },
            ) {
                if (always) {
                    Phone.chooseCallBy(e.pkg)
                    Nav.sheet = null
                } else by(context, e.pkg)
            }
        }
    }

    /** The people who can be rung with app [pkg], those on quick dial first; and the app itself. */
    @Composable
    fun People(pkg: String) {
        val context = LocalContext.current
        val found by
            produceState<List<Way>?>(null, pkg, Nav.resumes) {
                value = withContext(Dispatchers.IO) { ways(context) }.filter { it.pkg == pkg }
            }
        val e = apps().firstOrNull { it.pkg == pkg }
        Sheets.Frame(nameOf(pkg) + " call", { Sheets.Emblem(PhoneIcons.CALL) }) {
            if (e != null)
                Sheets.LinkRow("Open " + nameOf(pkg), picture = { AppIcon(e.key, 32.dp) }) {
                    Nav.sheet = null
                    Apps.open(context, e.key)
                }
            if (!Contacts.allowed(context))
                Sheets.LinkRow(
                    "Allow contacts to ring people from here",
                    picture = { KueSettings.Icon(PhoneIcons.CONTACT, 26.dp, K.KueBlue) },
                ) {
                    Host.askContacts()
                }
            val l = Store.layout
            val dial = l.panelWidgets.filterValues { it == Panels.DIAL }.keys.flatMap { l.dialFor(it) }
            val people = found ?: return@Frame
            val first = people.filter { it.person in dial }.sortedBy { dial.indexOf(it.person) }
            for (w in first + (people - first.toSet())) Sheets.LinkRow(
                w.name,
                picture = { KueSettings.Icon(PhoneIcons.CALL, 24.dp, K.Accent) },
            ) {
                Nav.sheet = null
                ring(context, w)
            }
        }
    }

    // A person on quick dial

    /** Rings [who] as quick dial is set to: by phone, by one app, or with the choice. */
    fun person(context: Context, who: Contacts.Person, scope: CoroutineScope, after: () -> Unit) {
        val number = who.number
        val by = Phone.dialBy
        fun phone() {
            if (number != null)
                check(who, PHONE) {
                    Contacts.callNow(context, number)
                    after()
                }
            else Ui.say(who.name + " has no number")
        }
        if (by == PHONE || apps().isEmpty()) {
            phone()
            return
        }
        scope.launch {
            val ways = withContext(Dispatchers.IO) { ways(context, who.id) }
            val one = ways.firstOrNull { it.pkg == by }
            when {
                one != null ->
                    check(who, one.pkg) {
                        ring(context, one)
                        after()
                    }
                ways.isEmpty() || by.isNotEmpty() -> {
                    if (by.isNotEmpty()) Ui.say(who.name + " isn't on " + nameOf(by) + ": ringing by phone")
                    phone()
                }
                else -> Nav.sheet = Sheet.CallWays(who.id, who.name, number)
            }
        }
    }

    // "Call Mary?"

    class Asking(val who: Contacts.Person, val by: String, val go: () -> Unit)

    var asking by mutableStateOf<Asking?>(null)

    /** Asks first, unless that is switched off. */
    private fun check(who: Contacts.Person, by: String, go: () -> Unit) {
        if (Phone.checkCall) asking = Asking(who, by, go) else go()
    }

    /** Their photo, their name, and a large No and Call: the same as Voice's own question. */
    @Composable
    fun Check() {
        val a = asking ?: return
        BackHandler { asking = null }
        Voice.Question(
            VoiceWords.Who(a.who.id, a.who.name),
            "Call " + a.who.name + "?",
            if (a.by == PHONE) "" else "By " + nameOf(a.by),
            "Call",
            { asking = null },
        ) {
            asking = null
            a.go()
        }
    }

    /** One person: by phone, or by each app they can be rung with. */
    @Composable
    fun Ways(id: Long, name: String, number: String?) {
        val context = LocalContext.current
        val found by produceState(emptyList<Way>(), id) { value = withContext(Dispatchers.IO) { ways(context, id) } }
        Sheets.Frame("Call $name", { Sheets.Emblem(PhoneIcons.CALL) }) {
            if (number != null)
                More.ChoiceRow("Phone", false, picture = { KueSettings.Icon(PhoneIcons.CALL, 28.dp, K.Accent) }) {
                    Nav.sheet = null
                    Contacts.callNow(context, number)
                }
            for (w in found) More.ChoiceRow(
                nameOf(w.pkg),
                false,
                picture = { apps().firstOrNull { it.pkg == w.pkg }?.let { AppIcon(it.key, 32.dp) } },
            ) {
                Nav.sheet = null
                ring(context, w)
            }
        }
    }

    /** Quick dial's own choice, among its settings. */
    @Composable
    fun DialChoice() {
        val by = listOf(PHONE, "") + apps().filter { it.pkg in DIRECT }.map { it.pkg }
        if (by.size > 2)
            KueSettings.Choices(
                "Tap a photo to call by",
                by.map { nameOf(it) },
                by.indexOf(Phone.dialBy).coerceAtLeast(0),
                K.look,
            ) {
                Phone.chooseDialBy(by[it])
            }
        KueSettings.Toggle("Check before calling", "Tap a photo, then Call.", Phone.checkCall, K.look) {
            Phone.chooseCheckCall(it)
        }
    }

    /** The apps that put their calls into the contacts, so a person can be rung with one tap. */
    private val DIRECT =
        setOf(
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "org.thoughtcrime.securesms",
            "com.viber.voip",
        )
}
