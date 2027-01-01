// v2027.1.1.1
package art.kquinn.kuephone

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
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

    /** The call an app refused until KuePhone may make calls, while Android asks for that. */
    private var refused: Way? = null

    /** Android's answer: with a yes the call that was waiting for it goes ahead. */
    fun permitted(context: Context, yes: Boolean) {
        val w = refused ?: return
        refused = null
        if (yes) ring(context, w) else Ui.say(nameOf(w.pkg) + " can't ring until KuePhone may make calls")
    }

    /** Rings by that app, straight away; kept on KuePhone's own page where that can be ([AppCall]). */
    fun ring(context: Context, w: Way) {
        if (AppCall.on(context, w.pkg)) {
            asking = null
            return
        }
        val i =
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(ContentUris.withAppendedId(ContactsContract.Data.CONTENT_URI, w.data), w.mime)
                .setPackage(w.pkg)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val e = apps().firstOrNull { it.pkg == w.pkg }
        val go = {
            if (!AppCall.begin(context, w)) asking = null
            runCatching { context.startActivity(i) }
                .onFailure { x ->
                    AppCall.drop()
                    asking = null
                    Report.note("call by " + w.pkg + ": " + x.message)
                    // The apps take a call only from one that may make calls itself.
                    val may = context.checkSelfPermission(Manifest.permission.CALL_PHONE)
                    if (x is SecurityException && may != PackageManager.PERMISSION_GRANTED) {
                        refused = w
                        Host.ask(Manifest.permission.CALL_PHONE)
                        return@onFailure
                    }
                    Ui.say(nameOf(w.pkg) + " wouldn't ring from here")
                    if (e != null) Apps.open(context, e.key)
                }
        }
        if (e != null && e.key in Phone.locked) {
            asking = null
            Guard.ask("Open " + e.label) { go() }
        } else go()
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

    /** How [id] is called: their own way when they have one, else what quick dial is set to (empty: it asks). */
    fun byOf(id: Long): String = Phone.ways[id] ?: Phone.dialBy

    /** Rings [who] their own way: by phone or by one app. With none set and more than one to choose from, it asks. */
    fun person(context: Context, who: Contacts.Person, scope: CoroutineScope, after: () -> Unit) {
        val number = who.number
        val by = byOf(who.id)
        fun dial() {
            if (number != null) Contacts.callNow(context, number)
            after()
        }
        fun phone() {
            if (number == null) Ui.say(who.name + " has no number")
            else if (Phone.checkCall) asking = Asking(who, listOf(Choice(PHONE) { dial() })) else dial()
        }
        if (by == PHONE || apps().isEmpty()) {
            phone()
            return
        }
        scope.launch {
            val ways = withContext(Dispatchers.IO) { ways(context, who.id) }
            val all =
                (if (number != null) listOf(Choice(PHONE) { dial() }) else emptyList()) +
                    ways.map { w ->
                        Choice(w.pkg) {
                            ring(context, w)
                            after()
                        }
                    }
            val one = all.firstOrNull { it.by == by }
            when {
                one != null -> if (Phone.checkCall) asking = Asking(who, listOf(one)) else one.go()
                ways.isEmpty() || by.isNotEmpty() -> {
                    if (by.isNotEmpty()) Ui.say(who.name + " isn't on " + nameOf(by) + ": ringing by phone")
                    phone()
                }
                else -> asking = Asking(who, all)
            }
        }
    }

    // "Call Mary?"

    /** One way to ring somebody: by phone or by app [by]. */
    class Choice(val by: String, val go: () -> Unit)

    /** The question on the screen: whether to ring [who], and by which of [ways] when there is more than one. */
    class Asking(val who: Contacts.Person, val ways: List<Choice>)

    var asking by mutableStateOf<Asking?>(null)

    /** Their photo, their name, and a large No and Call; or a No and each way to ring them. */
    @Composable
    fun Check() {
        val a = asking ?: return
        BackHandler { asking = null }
        var said by remember(a) { mutableStateOf(false) }
        val one = a.ways.singleOrNull()
        Voice.Question(
            VoiceWords.Who(a.who.id, a.who.name),
            "Call " + a.who.name + "?",
            if (one == null || one.by == PHONE) "" else "By " + nameOf(one.by),
            a.ways.map { w ->
                val app = if (one != null) null else apps().firstOrNull { it.pkg == w.by }
                Voice.Answer(
                    if (one != null) "Call" else nameOf(w.by),
                    app?.let { e -> { AppIcon(e.key, Voice.ROUND, Modifier.clip(CircleShape)) } },
                ) {
                    // By an app, the question goes as that opens ([ring]).
                    if (w.by == PHONE) asking = null
                    if (!said) w.go()
                    said = true
                }
            },
        ) {
            asking = null
        }
    }

    /**
     * How person [id] is called, to tap: asked each time, by phone, or by an app that can ring them. Says so when none
     * of the calling apps on this phone has them. [alone]: not one of a list of people.
     */
    @Composable
    fun Ways(id: Long, alone: Boolean = false) {
        val context = LocalContext.current
        val have = apps().filter { it.pkg in DIRECT }
        if (have.isEmpty()) return
        val found by
            produceState<List<Way>?>(null, id, Nav.resumes) {
                value = withContext(Dispatchers.IO) { ways(context, id) }
            }
        val apps = (found ?: return).map { it.pkg }
        if (apps.isEmpty()) {
            Words("Phone only. Not on " + have.joinToString(" or ") { nameOf(it.pkg) } + " on this phone.", 13, K.Soft)
            return
        }
        val by = listOf("", PHONE) + apps
        Styles.Chips(by.map { if (it.isEmpty()) "Ask" else nameOf(it) }, by.indexOf(byOf(id))) {
            Phone.chooseWay(id, by[it])
        }
        // Until it is set up, a call by WhatsApp opens WhatsApp.
        if (
            alone &&
                apps.any { AppCall.keeps(it) } &&
                Phone.callsStay &&
                !remember(Nav.resumes, KueAccess.on) { AppCall.ready(context) }
        )
            KueSettings.Go("Keep WhatsApp calls in KuePhone", "Not set up", K.look) { Nav.sheet = Sheet.StayCalls }
    }

    /** One person, held: how they are called, and what the phone plays when they ring. */
    @Composable
    fun Person(id: Long, name: String) {
        Sheets.Frame(name, { Sheets.Emblem(PhoneIcons.CONTACT) }) { Own(id, name) }
    }

    /** What is person [id]'s own: how they are called, and their ringtone. */
    @Composable
    fun Own(id: Long, name: String) {
        if (apps().any { it.pkg in DIRECT }) {
            KueSettings.GroupLabel("Call by", K.look)
            Ways(id, alone = true)
        }
        Ringtones.Go(id, name)
    }

    /** Everyone on quick dial [dial], each with how they are called. */
    @Composable
    fun Everyone(dial: Int) {
        val context = LocalContext.current
        val ids = Store.layout.dialWhole(dial)
        val names by
            produceState<Map<Long, String>?>(null, ids) {
                value =
                    withContext(Dispatchers.IO) {
                        ids.mapNotNull { id -> Contacts.person(context, id)?.let { id to it.name } }.toMap()
                    }
            }
        Sheets.Frame("How each is called", { Sheets.Emblem(PhoneIcons.CALL) }) {
            val known = names
            if (known == null) {
                Working("Getting your people")
                return@Frame
            }
            for (id in ids) known[id]?.let { name ->
                key(id) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Words(name, 15, bold = true)
                        Ways(id)
                    }
                }
            }
        }
    }

    /** Quick dial [dial]'s own choices, among its settings. */
    @Composable
    fun DialChoice(dial: Int) {
        val by = listOf("", PHONE) + apps().filter { it.pkg in DIRECT }.map { it.pkg }
        if (by.size > 2)
            KueSettings.Choices(
                "Tap a photo to call by",
                by.map { nameOf(it) },
                by.indexOf(Phone.dialBy).coerceAtLeast(0),
                K.look,
            ) {
                Phone.chooseDialBy(by[it])
            }
        if (by.size > 2 && Store.layout.dialWhole(dial).isNotEmpty()) {
            val own = Store.layout.dialWhole(dial).count { it in Phone.ways }
            KueSettings.Go("How each is called", if (own == 0) "" else "$own set", K.look) {
                Nav.sheet = Sheet.DialWays(dial)
            }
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
