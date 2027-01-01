// v2027.1.1.3
package art.kquinn.kuephone

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.telephony.PhoneNumberUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import art.kquinn.kuephone.KueSettings.field
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Messages in one plain place: what is waiting from any messaging app, to read and answer, then the phone's texts by
 * person, with an answer box. The phone's own messages app stays in charge of receiving, so nothing sent to it can be
 * lost; chats it keeps to itself (RCS) are seen here only while they wait, and it is one tap away.
 */
object Texts {
    /** Whether the Messages button opens it. The store's KuePhone can't read texts. */
    val on: Boolean
        get() = !BuildConfig.STORE && Phone.texts

    internal var seen by mutableIntStateOf(0)

    fun may(context: Context) =
        context.checkSelfPermission(Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED

    fun open(context: Context, number: String? = null) {
        val i = Intent(context, TextsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (number != null) i.putExtra("number", number)
        runCatching { context.startActivity(i) }
            .onFailure {
                Report.note("texts: " + it.message)
                Boot.say("Messages wouldn't open")
            }
    }

    /** Writes to [number]: here, or in the phone's own messages app. */
    fun to(context: Context, number: String) {
        if (on) open(context, number) else Contacts.text(context, number)
    }

    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    /**
     * Sends [words] to [number]; [done] hears whether they went. With no yes for sending, they are made ready in the
     * phone's own app.
     */
    fun send(context: Context, number: String, words: String, done: (Boolean) -> Unit = {}) {
        val app = context.applicationContext
        if (app.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            runCatching {
                app.startActivity(
                    Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(number)))
                        .putExtra("sms_body", words)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            done(false)
            return
        }
        scope.launch {
            val ok = Voice.sms(app, number, words)
            seen++
            done(ok)
        }
    }

    /** The app the phone's texts come to. */
    private fun phones(context: Context): String? = runCatching {
        Telephony.Sms.getDefaultSmsPackage(context)
    }
        .getOrNull()

    /** The phone's own messages app. */
    fun openPhones(context: Context) {
        val i = phones(context)?.let { context.packageManager.getLaunchIntentForPackage(it) }
        if (i == null || runCatching { context.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure)
            Boot.say("This phone has no messages app")
    }

    // Reading

    /** A conversation: its number (the first of several), who that is, and the last thing said. */
    data class Thread(
        val id: Long,
        val numbers: List<String>,
        val who: Pair<Long, String>?,
        val names: String,
        val last: String,
        val date: Long,
        val unread: Boolean,
    )

    /** One message. [picture]: where its picture is. */
    data class Said(
        val id: String,
        val words: String,
        val mine: Boolean,
        val date: Long,
        val failed: Boolean = false,
        val picture: Uri? = null,
    )

    fun threads(context: Context): List<Thread> = runCatching {
        if (!may(context)) return emptyList()
        val at = HashMap<Long, String>()
        context.contentResolver
            .query(Uri.parse("content://mms-sms/canonical-addresses"), null, null, null, null)
            ?.use { c ->
                val i = c.getColumnIndex("_id")
                val a = c.getColumnIndex("address")
                while (c.moveToNext()) at[c.getLong(i)] = c.getString(a).orEmpty()
            }
        val out = ArrayList<Thread>()
        context.contentResolver
            .query(
                Telephony.Threads.CONTENT_URI.buildUpon().appendQueryParameter("simple", "true").build(),
                arrayOf(
                    Telephony.Threads._ID,
                    Telephony.Threads.RECIPIENT_IDS,
                    Telephony.Threads.SNIPPET,
                    Telephony.Threads.DATE,
                    Telephony.Threads.READ,
                ),
                null,
                null,
                Telephony.Threads.DATE + " DESC",
            )
            ?.use { c ->
                while (c.moveToNext() && out.size < 200) {
                    val numbers =
                        c.getString(1)
                            .orEmpty()
                            .split(' ')
                            .mapNotNull { it.toLongOrNull()?.let { n -> at[n] } }
                            .filter { it.isNotBlank() }
                    if (numbers.isEmpty()) continue
                    val people = numbers.map { Spam.look(context, it) }
                    out +=
                        Thread(
                            c.getLong(0),
                            numbers,
                            people.first(),
                            people
                                .mapIndexed { i, p -> p?.second ?: Dialler.shown(context, numbers[i]) }
                                .joinToString(", "),
                            c.getString(2)?.takeIf { it.isNotBlank() } ?: "Picture",
                            c.getLong(3),
                            c.getInt(4) == 0,
                        )
                }
            }
        out
    }
        .onFailure { Report.note("texts: " + it.message) }
        .getOrDefault(emptyList())

    /** Unread texts of the last day, by who they are from; empty when KuePhone may not read texts. */
    fun unread(context: Context): List<Messages.Waiting> = runCatching {
        if (!on || !may(context)) return emptyList()
        val since = maxOf(System.currentTimeMillis() - 24 * 60 * 60 * 1000L, Phone.textsCleared)
        val out = LinkedHashMap<String, ArrayList<Pair<String, Long>>>()
        context.contentResolver
            .query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.THREAD_ID),
                Telephony.Sms.READ + "=0 AND " + Telephony.Sms.DATE + ">?",
                arrayOf(since.toString()),
                Telephony.Sms.DATE + " ASC",
            )
            ?.use { c ->
                while (c.moveToNext()) {
                    val from = c.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                    val words = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                    if (c.getLong(2) <= readUpTo(context, c.getLong(3))) continue
                    out.getOrPut(from) { ArrayList() } += words to c.getLong(2)
                }
            }
        out.map { (number, said) ->
            val name = Spam.look(context, number)?.second ?: Dialler.shown(context, number)
            Messages.Waiting(
                "sms:$number",
                Messages.TEXT,
                name,
                null,
                said.takeLast(6).map { name to it.first },
                said.last().second,
                null,
            )
        }
    }
        .onFailure { Report.note("unread texts: " + it.message) }
        .getOrDefault(emptyList())

    fun said(context: Context, thread: Long): List<Said> {
        val out = ArrayList<Said>()
        runCatching {
            context.contentResolver
                .query(
                    Telephony.Sms.CONTENT_URI,
                    arrayOf(Telephony.Sms._ID, Telephony.Sms.BODY, Telephony.Sms.TYPE, Telephony.Sms.DATE),
                    Telephony.Sms.THREAD_ID + " = ?",
                    arrayOf(thread.toString()),
                    Telephony.Sms.DATE + " DESC",
                )
                ?.use { c ->
                    while (c.moveToNext() && out.size < 300) out +=
                        Said(
                            "s" + c.getLong(0),
                            c.getString(1).orEmpty(),
                            c.getInt(2) != Telephony.Sms.MESSAGE_TYPE_INBOX,
                            c.getLong(3),
                            c.getInt(2) == Telephony.Sms.MESSAGE_TYPE_FAILED,
                        )
                }
        }
        runCatching {
            context.contentResolver
                .query(
                    Telephony.Mms.CONTENT_URI,
                    arrayOf(Telephony.Mms._ID, Telephony.Mms.MESSAGE_BOX, Telephony.Mms.DATE),
                    Telephony.Mms.THREAD_ID + " = ?",
                    arrayOf(thread.toString()),
                    Telephony.Mms.DATE + " DESC",
                )
                ?.use { c ->
                    var n = 0
                    while (c.moveToNext() && n++ < 60) {
                        val id = c.getLong(0)
                        var words = ""
                        var picture: Uri? = null
                        context.contentResolver
                            .query(
                                Uri.parse("content://mms/part"),
                                arrayOf("_id", "ct", "text"),
                                "mid = ?",
                                arrayOf(id.toString()),
                                null,
                            )
                            ?.use { p ->
                                while (p.moveToNext()) {
                                    val t = p.getString(1).orEmpty()
                                    if (t == "text/plain") words += p.getString(2).orEmpty()
                                    else if (t.startsWith("image/") && picture == null)
                                        picture = Uri.parse("content://mms/part/" + p.getLong(0))
                                }
                            }
                        if (words.isNotBlank() || picture != null)
                            out +=
                                Said(
                                    "m$id",
                                    words,
                                    c.getInt(1) != Telephony.Mms.MESSAGE_BOX_INBOX,
                                    c.getLong(2) * 1000,
                                    picture = picture,
                                )
                    }
                }
        }
        return out.sortedByDescending { it.date }
    }

    /** The first web address in [words], if there is one. */
    fun link(words: String): String? =
        Regex("(?:https?://|www\\.)[^\\s]+", RegexOption.IGNORE_CASE)
            .find(words)
            ?.value
            ?.trimEnd('.', ',', ')', '!', '?')

    // Its pages

    /** Who is being written to: a conversation, or a number with none yet. */
    internal data class With(
        val thread: Long?,
        val number: String,
        val name: String,
        val who: Pair<Long, String>?,
        val several: Boolean = false,
    )

    private fun Thread.with() = With(id, numbers.first(), names, who, numbers.size > 1)

    /** Whether a waiting text is from who the phone has as [name], at [number]. */
    private fun Messages.Waiting.isFrom(name: String, number: String): Boolean =
        from == name || group == name || PhoneNumberUtils.compare(from, number)

    internal var with by mutableStateOf<With?>(null)
    internal var picking by mutableStateOf(false)

    /** Its pages, one over another. */
    private sealed class Leaf {
        data object All : Leaf()

        data object Pick : Leaf()

        data class Talk(val with: With) : Leaf()
    }

    @Composable
    fun Page(onClose: () -> Unit) {
        val dens = LocalDensity.current
        CompositionLocalProvider(LocalDensity provides Density(dens.density, dens.fontScale * KueSettings.textScale)) {
            Box(Modifier.fillMaxSize().background(K.Page).systemBarsPadding().imePadding()) {
                val leaves =
                    listOfNotNull(
                        Leaf.All,
                        if (picking && with == null) Leaf.Pick else null,
                        with?.let { Leaf.Talk(it) },
                    )
                KueMotion.Stack(leaves, K.Page, same = { a, b -> a == b || a is Leaf.Talk && b is Leaf.Talk }) { leaf ->
                    Column(Modifier.fillMaxSize()) {
                        when (leaf) {
                            Leaf.All -> All(onClose)
                            Leaf.Pick -> Pick()
                            is Leaf.Talk -> Talk(leaf.with)
                        }
                    }
                }
            }
        }
    }

    /** The page's edges, for its lists. */
    private val EDGES = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)

    @Composable
    private fun ColumnScope.All(onClose: () -> Unit) {
        val context = LocalContext.current
        val may = remember(seen, Nav.resumes) { may(context) }
        val all by
            produceState<List<Thread>?>(null, seen, may) { value = withContext(Dispatchers.IO) { threads(context) } }
        Title("Messages", onClose)
        val list = all.orEmpty()
        val ours = remember { phones(context) }
        val fresh = Messages.waiting.reversed()
        // A conversation with something new in it is among the new ones, and not below as well.
        val rest = list.filter { t -> fresh.none { it.pkg == ours && it.isFrom(t.names, t.numbers.first()) } }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = EDGES) {
            if (!Dots.allowed(context))
                item(key = "dots") {
                    Sheets.LinkRow(
                        "Show WhatsApp and other new messages",
                        picture = { KueSettings.Icon(KueSettings.Icons.PRIVACY, 24.dp, K.KueBlue) },
                    ) {
                        Dots.ask(context)
                    }
                }
            if (!may)
                item(key = "may") {
                    Sheets.LinkRow(
                        "Allow your texts",
                        picture = { KueSettings.Icon(KueSettings.Icons.PRIVACY, 24.dp, K.KueBlue) },
                    ) {
                        (context as? Activity)?.requestPermissions(
                            arrayOf(
                                Manifest.permission.READ_SMS,
                                Manifest.permission.SEND_SMS,
                                Manifest.permission.READ_CONTACTS,
                            ),
                            Dialler.ROLE,
                        )
                    }
                }
            if (fresh.isNotEmpty())
                item(key = "h1") {
                    if (fresh.size == 1) Head("New")
                    else
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            KueSettings.GroupLabel("New", K.look, Modifier.weight(1f))
                            Button("Clear all", icon = PhoneIcons.CLEAR) {
                                for (m in fresh) Messages.clear(context, m)
                            }
                        }
                }
            items(fresh, key = { "w" + it.key }) { m ->
                Fresh(m, with(KueMotion) { glides() }) {
                    val t = list.firstOrNull { m.pkg == ours && m.isFrom(it.names, it.numbers.first()) }
                    if (t != null) with = t.with()
                    else Apps.all.firstOrNull { it.pkg == m.pkg }?.let { Apps.open(context, it.key) }
                }
            }
            if (rest.isNotEmpty() && fresh.isNotEmpty()) item(key = "h2") { Head("Earlier") }
            items(rest, key = { "t" + it.id }) { t ->
                val new = t.unread && t.date > readUpTo(context, t.id)
                Line(
                    t.who?.first,
                    t.who?.second,
                    t.names,
                    Dialler.whenWas(t.date),
                    with(KueMotion) { glides() }.clickable(role = Role.Button) { with = t.with() },
                ) {
                    Text(
                        t.last.replace('\n', ' '),
                        color = if (new) K.Ink else K.Soft,
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        fontFamily = K.Poppins,
                        fontWeight = if (new) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (may && all != null && list.isEmpty() && fresh.isEmpty())
                item { Words("No messages yet", 17, K.Soft, modifier = Modifier.padding(vertical = 16.dp)) }
            item(key = "own") {
                Sheets.LinkRow(
                    "Open the phone's messages app",
                    picture = { KueSettings.Icon(PhoneIcons.MESSAGE, 24.dp, K.Soft) },
                ) {
                    openPhones(context)
                }
            }
        }
        // The two ways to begin one, where a thumb reaches.
        Row(Modifier.fillMaxWidth().background(K.Panel)) {
            Begin(KueSettings.Icons.MIC, "Speak a message", K.Accent, Modifier.weight(1f)) {
                whenAllowed(context) { Voice.start(context, VoiceWords.Ask.Text("")) }
            }
            Begin(KueSettings.Icons.EDIT, "Write a message", K.Ink, Modifier.weight(1f)) { picking = true }
        }
    }

    @Composable
    private fun Begin(sign: String, words: String, colour: Color, modifier: Modifier, onTap: () -> Unit) =
        Column(
            modifier
                .heightIn(min = 76.dp)
                .clickable(role = Role.Button, onClickLabel = words, onClick = onTap)
                .padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            KueSettings.Icon(sign, 32.dp, colour, 2.2f)
            Spacer(Modifier.height(4.dp))
            Words(words, 15, colour, bold = true, centre = true)
        }

    /** One conversation in a list: their face, who and when, and under that [said]. */
    @Composable
    private fun Line(
        id: Long?,
        face: String?,
        name: String,
        time: String,
        modifier: Modifier = Modifier,
        app: String = "",
        said: @Composable () -> Unit,
    ) {
        Row(modifier.fillMaxWidth().padding(vertical = 10.dp)) {
            Dialler.Face(id, face, 52)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Words(name, 17, K.Ink, bold = true)
                if (app.isNotEmpty() || time.isNotEmpty())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (app.isNotEmpty()) Words(app, 13, K.KueBlue)
                        Words(time, 13, K.Soft)
                    }
                said()
            }
        }
    }

    private fun reads(context: Context) = context.getSharedPreferences("texts read", Context.MODE_PRIVATE)

    /** When conversation [id] was last read here. KuePhone can't tell the phone's own messages app that it was. */
    private fun readUpTo(context: Context, id: Long): Long =
        maxOf(Phone.textsCleared, reads(context).getLong(id.toString(), 0L))

    @Composable
    private fun Head(text: String) = KueSettings.GroupLabel(text, K.look, Modifier.padding(top = 12.dp, bottom = 4.dp))

    /**
     * Something waiting in any messaging app: who, when and what they said, to answer by hand or aloud and to clear
     * from here. [open]: shows the whole conversation.
     */
    @Composable
    internal fun Fresh(m: Messages.Waiting, modifier: Modifier = Modifier, open: (() -> Unit)? = null) {
        val context = LocalContext.current
        var words by remember(m.key) { mutableStateOf("") }
        var writing by remember(m.key) { mutableStateOf(false) }
        var sent by remember(m.key) { mutableStateOf(false) }
        // Who it is from, and the number to answer at when its notification has no answer of its own.
        val from by
            produceState<Pair<Long?, String?>>(null to null, m) {
                value = withContext(Dispatchers.IO) { from(context, m) }
            }
        val (id, number) = from
        val texts = remember { phones(context) }
        BackHandler(enabled = writing) { writing = false }
        val gone = {
            writing = false
            sent = true
            // Seen to have gone; its own app may still be at work on the notification too.
            Handler(Looper.getMainLooper()).postDelayed({ Messages.clear(context, m) }, 2_500)
        }
        val speak = {
            writing = false
            speak(context, VoiceWords.Who(id ?: 0L, m.group ?: m.from), number, m)
        }
        Column(modifier.fillMaxWidth()) {
            Line(
                id.takeIf { m.group == null },
                m.from.takeIf { m.group == null },
                m.group ?: m.from,
                Dialler.whenWas(m.time),
                if (open == null) Modifier else Modifier.clickable(role = Role.Button, onClick = open),
                // A text is a text, whichever app the phone keeps them in.
                if (m.pkg == texts) "" else Apps.all.firstOrNull { it.pkg == m.pkg }?.label.orEmpty(),
            ) {
                for ((by, text) in m.lines) Words(if (m.group != null) "$by: $text" else text, 17, K.Ink)
            }
            if (sent) Words("Sent", 17, K.Good, bold = true, modifier = Modifier.padding(bottom = 10.dp))
            else if (writing)
                Writing(words, { words = it }, "Your answer", asks = true, onSpeak = speak) {
                    val t = words.trim()
                    if (m.answer == null && number != null)
                        whenAllowed(context) {
                            send(context, number, t) { ok -> if (ok) gone() else Boot.say("That didn't send") }
                        }
                    else if (m.answer?.send(context, t) == true) gone() else Boot.say("That didn't send")
                }
            else
                FlowRow(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (m.answer != null || number != null) {
                        Button("Reply", main = true, icon = KueSettings.Icons.EDIT) { writing = true }
                        Button("Speak", icon = KueSettings.Icons.MIC) { speak() }
                    }
                    Button("Clear", icon = PhoneIcons.CLEAR) { Messages.clear(context, m) }
                }
        }
    }

    /** Who a waiting message is from, of the contacts, and the number to text when it can't be answered in its app. */
    private fun from(context: Context, m: Messages.Waiting): Pair<Long?, String?> {
        val number = if (m.answer != null) null else numberOf(context, m)
        val known = (number ?: m.from.takeIf { callable(it) })?.let { Spam.look(context, it)?.first }
        val id = known ?: Contacts.search(context, m.from).firstOrNull { it.name.equals(m.from, ignoreCase = true) }?.id
        return id to number
    }

    private fun callable(s: String) = s.count { it.isDigit() } >= 5 && s.none { it.isLetter() }

    /**
     * A message to [who], spoken: taken down, read back, and sent once it is agreed: as the answer to [m], or else to
     * [number] as a text.
     */
    private fun speak(context: Context, who: VoiceWords.Who, number: String?, m: Messages.Waiting? = null) {
        val app = context.applicationContext
        val say = {
            Voice.write(context, who) { words ->
                val sent =
                    if (m?.answer != null) Voice.sent(m.answer.send(app, words)) else Voice.textTo(app, number!!, words)
                seen++
                if (sent.ok && m != null) Messages.clear(app, m)
                sent
            }
        }
        if (m?.answer != null) say() else if (number != null) whenAllowed(context) { say() }
    }

    /** The number a waiting text came from: as the phone has it, else the one its name has in the contacts. */
    internal fun numberOf(context: Context, m: Messages.Waiting): String? {
        if (m.pkg == Messages.TEXT) return m.key.removePrefix("sms:")
        if (m.group != null || m.pkg != phones(context)) return null
        if (callable(m.from)) return m.from
        return inbox(context, m.lines.last().second)
            ?: Contacts.search(context, m.from).firstOrNull { it.name.equals(m.from, ignoreCase = true) }?.number
    }

    /** Who sent the newest text that says [words]. */
    private fun inbox(context: Context, words: String): String? = runCatching {
        if (!may(context)) null
        else
            context.contentResolver
                .query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    arrayOf(Telephony.Sms.ADDRESS),
                    Telephony.Sms.BODY + " = ?",
                    arrayOf(words),
                    Telephony.Sms.DATE + " DESC",
                )
                ?.use { c -> if (c.moveToFirst()) c.getString(0)?.takeIf { it.any { ch -> ch.isDigit() } } else null }
    }
        .getOrNull()

    /** Where words are written, with the microphone before it to say them instead, and the button that sends them. */
    @Composable
    private fun Writing(
        words: String,
        onChange: (String) -> Unit,
        hint: String,
        asks: Boolean = false,
        onSpeak: (() -> Unit)?,
        onSend: () -> Unit,
    ) {
        val focus = remember { FocusRequester() }
        // Asked for by a button, it is ready to be typed in.
        if (asks) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
        val empty = words.isBlank()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            if (onSpeak != null)
                Box(Modifier.offset(x = (-8).dp)) {
                    Press(KueSettings.Icons.MIC, "Speak it", if (empty) K.Accent else K.Soft, true, onSpeak)
                }
            Box(Modifier.weight(1f).field(K.look), contentAlignment = Alignment.CenterStart) {
                if (words.isEmpty()) Words(hint, 17, K.Soft)
                KueUpdate.Typing(words)
                BasicTextField(
                    words,
                    onChange,
                    textStyle = TextStyle(color = K.Ink, fontSize = 17.sp, fontFamily = K.Poppins),
                    cursorBrush = SolidColor(K.Accent),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
            }
            Box(Modifier.offset(x = 8.dp)) {
                Press(
                    "M4 12L20 4l-5 16-3.5-6.5zM11.5 13.5L20 4",
                    "Send",
                    if (empty) K.Soft else K.Accent,
                    !empty,
                    onSend,
                )
            }
        }
    }

    @Composable
    private fun Press(sign: String, does: String, colour: Color, can: Boolean, onTap: () -> Unit) =
        Box(
            Modifier.size(52.dp)
                .clip(CircleShape)
                .clickable(enabled = can, role = Role.Button, onClickLabel = does, onClick = onTap)
                .semantics { contentDescription = does },
            contentAlignment = Alignment.Center,
        ) {
            KueSettings.Icon(sign, 28.dp, colour, 2.2f)
        }

    /** One thing in a conversation as it is drawn. */
    internal sealed class Shown {
        /** A message, with its [time] under it when the next isn't from the same side and close behind. */
        data class One(val m: Said, val time: Boolean) : Shown()

        data class Day(val words: String) : Shown()
    }

    /** [said], the newest first, with the day over the first message of each. */
    internal fun shown(said: List<Said>, today: LocalDate = LocalDate.now()): List<Shown> {
        fun day(m: Said) = Instant.ofEpochMilli(m.date).atZone(ZoneId.systemDefault()).toLocalDate()
        val out = ArrayList<Shown>()
        for ((i, m) in said.withIndex()) {
            val after = said.getOrNull(i - 1)
            val last = after == null || after.mine != m.mine || after.date - m.date > 5 * 60_000 || day(after) != day(m)
            out += Shown.One(m, last || m.failed)
            val d = day(m)
            if (said.getOrNull(i + 1)?.let { day(it) } != d)
                out +=
                    Shown.Day(
                        when {
                            d == today -> "Today"
                            d == today.minusDays(1) -> "Yesterday"
                            d.isAfter(today.minusDays(7)) -> d.format(DateTimeFormatter.ofPattern("EEEE", Locale.UK))
                            d.year == today.year -> d.format(DateTimeFormatter.ofPattern("d MMMM", Locale.UK))
                            else -> d.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK))
                        }
                    )
        }
        return out
    }

    @Composable
    private fun ColumnScope.Talk(w: With) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val may = remember(seen, Nav.resumes) { may(context) }
        // A number with no conversation yet has one once something is sent.
        val thread by
            produceState(w.thread, seen, w, may) {
                if (value == null && may)
                    value =
                        withContext(Dispatchers.IO) {
                            threads(context)
                                .firstOrNull { t ->
                                    t.numbers.size == 1 && PhoneNumberUtils.compare(t.numbers.first(), w.number)
                                }
                                ?.id
                        }
            }
        val said by
            produceState<List<Said>?>(null, thread, seen) {
                val t = thread
                value = if (t == null) emptyList() else withContext(Dispatchers.IO) { said(context, t) }
            }
        // Read here, it is new nowhere else: its notification goes, and the count with it.
        val new = Messages.waiting.filter { it.pkg == phones(context) && it.isFrom(w.name, w.number) }
        LaunchedEffect(new) { for (m in new) Messages.clear(context, m) }
        LaunchedEffect(thread, seen) {
            thread?.let { reads(context).edit().putLong(it.toString(), System.currentTimeMillis()).apply() }
        }
        val speak = { speak(context, VoiceWords.Who(w.who?.first ?: 0L, w.name), w.number) }
        var words by remember(w) { mutableStateOf("") }
        var sending by remember(w) { mutableStateOf<String?>(null) }
        Title(
            w.name,
            { with = null },
            form = true,
            start = { Dialler.Face(w.who?.first, w.who?.second, 36) },
            end =
                if (w.several) null
                else
                    ({
                        IconButton(PhoneIcons.CALL, "Call") {
                            if (Dialler.on) Dialler.ring(context, w.number) else Contacts.callNow(context, w.number)
                        }
                    }),
        )
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            reverseLayout = true,
            verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom),
        ) {
            sending?.let { s ->
                item(key = "sending") {
                    Bubble(Said("sending", s, true, System.currentTimeMillis()), "Sending", K.Soft)
                }
            }
            items(
                shown(said.orEmpty()),
                key = { if (it is Shown.One) it.m.id else "day " + (it as Shown.Day).words },
            ) { one ->
                if (one is Shown.Day)
                    Words(
                        one.words,
                        13,
                        K.Soft,
                        bold = true,
                        centre = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                else Told((one as Shown.One).m, one.time, w.who == null)
            }
        }
        // Nobody has written yet: the way to begin is in the middle of the page.
        val first = said?.isEmpty() == true && sending == null && words.isEmpty() && !w.several
        if (first)
            Column(
                Modifier.fillMaxWidth()
                    .clickable(role = Role.Button, onClickLabel = "Speak your message", onClick = speak)
                    .padding(vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                KueSettings.Icon(KueSettings.Icons.MIC, 72.dp, K.Accent, 1.8f)
                Spacer(Modifier.height(12.dp))
                Words("Tap to speak your message", 20, K.Ink, bold = true, centre = true)
                Words("Or write it below", 15, K.Soft, centre = true)
            }
        if (w.several) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Sheets.LinkRow(
                    "Answer this group in the phone's messages app",
                    picture = { KueSettings.Icon(PhoneIcons.MESSAGE, 24.dp, K.Accent) },
                ) {
                    openPhones(context)
                }
            }
            return
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            BetweenUi.UnderText(w.number, w.name, words) { words = "" }
            Writing(words, { words = it }, "Message", onSpeak = speak.takeIf { !first }) {
                val t = words.trim()
                whenAllowed(context) {
                    words = ""
                    sending = t
                    send(context, w.number, t) { ok ->
                        scope.launch {
                            delay(400)
                            sending = null
                            if (!ok) {
                                words = t
                                Boot.say("That didn't send")
                            }
                        }
                    }
                }
            }
        }
    }

    /** A message in a conversation, and the link in it; [stranger]: from nobody the phone knows. */
    @Composable
    private fun Told(m: Said, time: Boolean, stranger: Boolean) {
        val context = LocalContext.current
        val url = if (m.mine) null else link(m.words)
        Column {
            Bubble(
                m,
                if (m.failed) "Not sent" else if (time) Clocks.at(Date(m.date)) else "",
                if (m.failed) K.Bad else K.Soft,
            )
            if (url != null && stranger)
                Words(
                    "You don't know this sender. Its link may not be safe.",
                    13,
                    K.Accent,
                    modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
                )
            else if (url != null)
                Button("Open link", icon = KueSettings.Icons.WEB) {
                    runCatching {
                        context.startActivity(
                            Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse(if (url.startsWith("www", true)) "https://$url" else url),
                                )
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                }
        }
    }

    /** Asked already for the yes to send: with a no, the phone's own app is used. */
    private var asked = false
    private var after: (() -> Unit)? = null

    /** Does [send], once Android has been asked for the yes to send texts the first time there is one to go. */
    private fun whenAllowed(context: Context, send: () -> Unit) {
        val may = context.checkSelfPermission(Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
        if (may || asked || context !is Activity) {
            send()
            return
        }
        asked = true
        after = send
        context.requestPermissions(arrayOf(Manifest.permission.SEND_SMS), ASK)
    }

    /** Android has answered: what was waiting for that goes, by the phone's own app after a no. */
    internal fun answered(code: Int) {
        if (code != ASK) return
        after?.invoke()
        after = null
    }

    private const val ASK = 4712

    @Composable
    private fun Bubble(m: Said, under: String, ink: Color) {
        val context = LocalContext.current
        val copy = {
            context
                .getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Message", m.words))
            Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
        }
        Column(Modifier.fillMaxWidth(), horizontalAlignment = if (m.mine) Alignment.End else Alignment.Start) {
            Column(
                Modifier.widthIn(max = 290.dp)
                    .clip(RoundedCornerShape(16.dp, 16.dp, if (m.mine) 4.dp else 16.dp, if (m.mine) 16.dp else 4.dp))
                    .background(if (m.mine) K.KueBlue.copy(alpha = 0.3f) else K.Panel)
                    .combinedClickable(onLongClickLabel = "Copy", onLongClick = { copy() }) {}
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val p = m.picture
                if (p != null) {
                    val b by
                        produceState<ImageBitmap?>(null, p) {
                            value =
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        context.contentResolver
                                            .openInputStream(p)
                                            ?.use {
                                                BitmapFactory.decodeStream(
                                                    it,
                                                    null,
                                                    BitmapFactory.Options().apply {
                                                        inSampleSize = 2
                                                    },
                                                )
                                            }
                                            ?.asImageBitmap()
                                    }
                                        .getOrNull()
                                }
                        }
                    b?.let {
                        Image(
                            it,
                            contentDescription = "Picture",
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.FillWidth,
                        )
                    }
                }
                if (m.words.isNotBlank()) Words(m.words, 17, K.Ink)
            }
            if (under.isNotEmpty())
                Words(under, 12, ink, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
        }
    }

    /** Who to write to: a name, or a number typed in full. */
    @Composable
    private fun ColumnScope.Pick() {
        val context = LocalContext.current
        var find by remember { mutableStateOf("") }
        val all by
            produceState(emptyList<Dialler.Entry>(), seen) {
                value = withContext(Dispatchers.IO) { Dialler.everyone(context) }
            }
        // Those on quick dial come first, in their order there.
        val near = remember { Voice.near(Store.layout).withIndex().associate { it.value to it.index } }
        Title("Write to", { picking = false })
        Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) { Find(find, "Name or number") { find = it } }
        val digits = find.filter { it.isDigit() || it == '+' }
        val list =
            all.filter {
                    find.isBlank() ||
                        it.name.contains(find.trim(), true) ||
                        digits.length >= 3 && it.number.filter { c -> c.isDigit() }.contains(digits.trimStart('+'))
                }
                .sortedWith(compareBy({ near[it.id] ?: Int.MAX_VALUE }, { !it.starred }))
        fun go(number: String, name: String, who: Pair<Long, String>?) {
            picking = false
            with = With(null, number, name, who)
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = EDGES) {
            if (digits.length >= 5 && find.none { it.isLetter() })
                item(key = "number") {
                    Sheets.LinkRow(
                        Dialler.shown(context, digits),
                        picture = { KueSettings.Icon(PhoneIcons.MESSAGE, 24.dp, K.Accent) },
                    ) {
                        go(digits, Dialler.shown(context, digits), null)
                    }
                }
            items(list.take(200), key = { "" + it.id + it.number }) { e ->
                Row(
                    with(KueMotion) { glides() }
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) { go(e.number, e.name, e.id to e.name) }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Dialler.Face(e.id, e.name, 48)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Words(e.name, 17, K.Ink)
                        Words(Dialler.shown(context, e.number), 13, K.Soft)
                    }
                }
            }
        }
    }
}

/** The messages' own window. */
class TextsActivity : ComponentActivity() {
    private val changed =
        object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(self: Boolean) {
                Texts.seen++
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Boot.start(this)
        enableEdgeToEdge(
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        if (savedInstanceState == null) take(intent)
        setContent {
            Texts.Page { finish() }
            Voice.Panel()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    private fun take(i: Intent) {
        Texts.picking = false
        val n = i.getStringExtra("number")
        Texts.with = null
        if (n != null)
            kotlin.concurrent.thread {
                val who = Spam.look(this, n)
                runOnUiThread { Texts.with = Texts.With(null, n, who?.second ?: Dialler.shown(this, n), who) }
            }
    }

    override fun onStart() {
        super.onStart()
        Voice.back()
        Texts.seen++
        runCatching { contentResolver.registerContentObserver(Uri.parse("content://mms-sms/"), true, changed) }
    }

    override fun onStop() {
        super.onStop()
        Voice.left()
        runCatching { contentResolver.unregisterContentObserver(changed) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Texts.answered(requestCode)
        if (requestCode == Voice.ASK)
            Voice.permitted(this, grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED)
        Texts.seen++
    }
}
