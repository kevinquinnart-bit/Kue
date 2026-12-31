// v2026.12.31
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
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.telephony.PhoneNumberUtils
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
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
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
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
import kotlin.math.abs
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

    /** The phone's own messages app. */
    fun phones(context: Context) {
        val pkg = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        val i = pkg?.let { context.packageManager.getLaunchIntentForPackage(it) }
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
        val since = System.currentTimeMillis() - 24 * 60 * 60 * 1000L
        val out = LinkedHashMap<String, ArrayList<Pair<String, Long>>>()
        context.contentResolver
            .query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE),
                Telephony.Sms.READ + "=0 AND " + Telephony.Sms.DATE + ">?",
                arrayOf(since.toString()),
                Telephony.Sms.DATE + " ASC",
            )
            ?.use { c ->
                while (c.moveToNext()) {
                    val from = c.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                    val words = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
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
        val ours = remember { runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull() }
        // A text that is waiting is in its conversation below already.
        val fresh =
            Messages.waiting.reversed().filter { m ->
                !(m.pkg == ours && list.any { t -> t.names == m.from && abs(t.date - m.time) < 180_000 })
            }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = EDGES) {
            item(key = "new") {
                Button("Write a message", main = true, icon = KueSettings.Icons.EDIT) { picking = true }
            }
            if (!Dots.allowed(context))
                item(key = "dots") {
                    Sheets.LinkRow(
                        "Show WhatsApp and other new messages",
                        picture = { KueSettings.Icon(KueSettings.Icons.PRIVACY, 24.dp, K.KueBlue) },
                    ) {
                        Dots.ask(context)
                    }
                }
            if (fresh.isNotEmpty()) item(key = "h1") { Head("New") }
            items(fresh, key = { "w" + it.key }) { Fresh(it, with(KueMotion) { glides() }) }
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
            if (list.isNotEmpty()) item(key = "h2") { Head("Texts") }
            items(list, key = { "t" + it.id }) { t ->
                Row(
                    with(KueMotion) { glides() }
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.Button) {
                            with = With(t.id, t.numbers.first(), t.names, t.who, t.numbers.size > 1)
                        }
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Dialler.Face(t.who?.first, t.who?.second, 48)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Words(t.names, 17, K.Ink, bold = true)
                        One(t.last, if (t.unread) K.Ink else K.Soft)
                    }
                    Spacer(Modifier.width(8.dp))
                    Words(day(t.date), 12, if (t.unread) K.Accent else K.Soft)
                }
            }
            if (may && all != null && list.isEmpty())
                item { Words("No texts yet", 15, K.Soft, modifier = Modifier.padding(vertical = 16.dp)) }
            item(key = "own") {
                Sheets.LinkRow(
                    "Open the phone's messages app",
                    picture = { KueSettings.Icon(PhoneIcons.MESSAGE, 24.dp, K.Soft) },
                ) {
                    phones(context)
                }
            }
        }
    }

    /** One line, with more to it when it ends in dots. */
    @Composable
    private fun One(text: String, colour: androidx.compose.ui.graphics.Color) =
        Text(
            text.replace('\n', ' '),
            color = colour,
            fontSize = 15.sp,
            fontFamily = K.Poppins,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )

    @Composable
    private fun Head(text: String) = KueSettings.GroupLabel(text, K.look, Modifier.padding(top = 12.dp, bottom = 4.dp))

    private fun day(t: Long): String {
        val d = Instant.ofEpochMilli(t).atZone(ZoneId.systemDefault()).toLocalDate()
        return if (d == LocalDate.now()) Clocks.at(Date(t))
        else d.format(DateTimeFormatter.ofPattern("d MMM", Locale.UK))
    }

    /** Something waiting in any messaging app, answered from here when that app lets it be. */
    @Composable
    private fun Fresh(m: Messages.Waiting, modifier: Modifier) {
        val context = LocalContext.current
        var words by remember(m.key) { mutableStateOf("") }
        var writing by remember(m.key) { mutableStateOf(false) }
        Column(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words(m.group ?: m.from, 17, K.Ink, bold = true, modifier = Modifier.weight(1f))
                Words(Apps.all.firstOrNull { it.pkg == m.pkg }?.label ?: "", 13, K.KueBlue)
            }
            for ((by, text) in m.lines) Words(if (m.group != null) "$by: $text" else text, 17, K.Ink)
            if (writing)
                Writing(words, { words = it }, "Your answer") {
                    if (m.answer?.send(context, words.trim()) == true) {
                        writing = false
                        words = ""
                    } else Boot.say("That didn't send")
                }
            else
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (m.answer != null) Button("Reply", main = true, icon = KueSettings.Icons.EDIT) { writing = true }
                    Button("Open", icon = KueSettings.Icons.OPEN) {
                        Apps.all.firstOrNull { it.pkg == m.pkg }?.let { Apps.open(context, it.key) }
                    }
                }
        }
    }

    /** Where words are written, and the button that sends them. */
    @Composable
    private fun Writing(words: String, onChange: (String) -> Unit, hint: String, onSend: () -> Unit) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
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
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Box(
                Modifier.size(52.dp)
                    .clip(CircleShape)
                    .clickable(
                        enabled = words.isNotBlank(),
                        role = Role.Button,
                        onClickLabel = "Send",
                        onClick = onSend,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                KueSettings.Icon(
                    "M4 12L20 4l-5 16-3.5-6.5zM11.5 13.5L20 4",
                    26.dp,
                    if (words.isBlank()) K.Soft else K.Accent,
                    2f,
                )
            }
        }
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
                item(key = "sending") { Bubble(Said("sending", s, true, System.currentTimeMillis()), "Sending") }
            }
            items(said.orEmpty(), key = { it.id }) { m ->
                Bubble(m, day(m.date) + if (m.failed) ", not sent" else "")
                val url = if (m.mine) null else link(m.words)
                if (url != null) {
                    if (w.who == null)
                        Words(
                            "You don't know this sender. Its link may not be safe.",
                            13,
                            K.Accent,
                            modifier = Modifier.padding(start = 8.dp, bottom = 2.dp),
                        )
                    else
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
        }
        if (w.several) {
            Box(Modifier.padding(horizontal = 16.dp)) {
                Sheets.LinkRow(
                    "Answer this group in the phone's messages app",
                    picture = { KueSettings.Icon(PhoneIcons.MESSAGE, 24.dp, K.Accent) },
                ) {
                    phones(context)
                }
            }
            return
        }
        Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            BetweenUi.UnderText(w.number, w.name, words) { words = "" }
            Writing(words, { words = it }, "Message") {
                val t = words.trim()
                if (
                    context.checkSelfPermission(Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED &&
                        context is Activity &&
                        !asked
                ) {
                    asked = true
                    context.requestPermissions(arrayOf(Manifest.permission.SEND_SMS), Dialler.ROLE)
                } else {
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

    /** Asked already for the yes to send: with a no, the phone's own app is used. */
    private var asked = false

    @Composable
    private fun Bubble(m: Said, under: String) {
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
            Words(under, 12, K.Soft, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp))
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
        Title("Write to", { picking = false })
        Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)) { Find(find, "Name or number") { find = it } }
        val digits = find.filter { it.isDigit() || it == '+' }
        val list =
            all.filter {
                    find.isBlank() ||
                        it.name.contains(find.trim(), true) ||
                        digits.length >= 3 && it.number.filter { c -> c.isDigit() }.contains(digits.trimStart('+'))
                }
                .sortedBy { !it.starred }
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
            SystemBarStyle.dark(Color.TRANSPARENT),
            SystemBarStyle.dark(Color.TRANSPARENT),
        )
        if (savedInstanceState == null) take(intent)
        setContent { Texts.Page { finish() } }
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
        Texts.seen++
        runCatching { contentResolver.registerContentObserver(Uri.parse("content://mms-sms/"), true, changed) }
    }

    override fun onStop() {
        super.onStop()
        runCatching { contentResolver.unregisterContentObserver(changed) }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        Texts.seen++
    }
}
