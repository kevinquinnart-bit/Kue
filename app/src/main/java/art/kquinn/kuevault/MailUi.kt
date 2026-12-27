// v2026.12.27.4
package art.kquinn.kuevault

// Mail: the archive out of Gmail, as pages.

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import art.kquinn.kuevault.KueMotion.glides
import art.kquinn.kuevault.KueSettings.field
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.mail.Part
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeUtility
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Mail's own drawn icons, in the Kue style. */
object MailIcons {
    const val MAIL = "M3.5 6.5h17v11h-17zM3.5 7l8.5 6.5L20.5 7"
    const val CLIP = "M16.5 9.5l-6.4 6.4a2.8 2.8 0 0 1-4-4l7-7a1.9 1.9 0 0 1 2.7 2.7l-6.9 6.9a.9.9 0 0 1-1.3-1.3l6-6"
    const val STOP = "M7 7h10v10H7z"
}

object MailUi {
    private val look
        get() = K.look

    const val APP_PASSWORDS = "https://myaccount.google.com/apppasswords"

    @Composable
    fun Show(onBack: () -> Unit, onChoosePlace: () -> Unit, onOpen: (MailHit) -> Unit) {
        Column(Modifier.fillMaxSize()) {
            Title("Mail", onBack)
            if (Mail.account.isEmpty()) Connect() else Archive(onChoosePlace, onOpen)
        }
    }

    /** Signing in to Gmail: the address and an app password, nothing else. */
    @Composable
    private fun Connect() {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var address by remember { mutableStateOf("") }
        var password by remember { mutableStateOf("") }
        var busy by remember { mutableStateOf(false) }
        var said by remember { mutableStateOf("") }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KueSettings.Icon(MailIcons.MAIL, 56.dp, KueSettings.deepened(Color(Section.MAIL.colour)), 1.6f)
            Words("Bring your mail out of Gmail", 20, bold = true)
            Words(
                "A year at a time, onto this phone and a second place of yours, checked email by email. Then Gmail can be emptied.",
                15,
                K.Soft,
            )
            Ui.Field("Gmail address", address, "you@gmail.com") { address = it }
            Ui.Field("App password", password, "16 letters from Google", secret = true) { password = it }
            Row(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable {
                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(APP_PASSWORDS))) }
                    }
                    .padding(vertical = 6.dp)
            ) {
                Words("Make an app password: $APP_PASSWORDS (Google asks for 2-Step Verification first)", 15, K.KueBlue)
            }
            if (busy)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = K.KueBlue, strokeWidth = 2.5.dp)
                    Spacer(Modifier.width(12.dp))
                    Words("Checking with Gmail", 13, K.Soft)
                }
            else
                Button("Connect", main = true) {
                    busy = true
                    scope.launch {
                        said = Mail.connect(context, address, password)
                        busy = false
                    }
                }
            if (said.isNotEmpty()) Words(said, 13, K.Soft)
        }
    }

    @Composable
    private fun Archive(onChoosePlace: () -> Unit, onOpen: (MailHit) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var words by remember { mutableStateOf("") }
        var hits by remember { mutableStateOf(emptyList<MailHit>()) }
        var asking by remember { mutableStateOf<Int?>(null) }
        var all by remember { mutableStateOf(false) }
        val place = Vault.homeOf(Section.MAIL)
        LaunchedEffect(words, Mail.running, Mail.years.sumOf { it.onPhone }) {
            hits =
                withContext(Dispatchers.IO) {
                    runCatching { Mail.index(context).search(Mail.account, words) }.getOrDefault(emptyList())
                }
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            item("who") {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    KueSettings.Icon(MailIcons.MAIL, 22.dp, KueSettings.deepened(Color(Section.MAIL.colour)))
                    Spacer(Modifier.width(10.dp))
                    Words(Mail.account, 15, modifier = Modifier.weight(1f))
                    if (!Mail.running) Button("Disconnect") { Mail.disconnect(context) }
                }
            }
            item("place") {
                Row(
                    Modifier.fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onChoosePlace),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(KueSettings.Icons.BACKUP, 20.dp, K.Soft)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Words("Backup copy", 13, K.Soft)
                        Words(
                            place?.label ?: "Choose a place",
                            15,
                            if (place == null) K.Accent else K.Ink,
                            bold = place == null,
                        )
                    }
                }
                if (place == null)
                    Words(
                        "Mail only leaves Gmail once it's in two places: this phone and this copy.",
                        13,
                        K.Soft,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
            }
            item("work") {
                Spacer(Modifier.height(6.dp))
                if (Mail.running) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = K.KueBlue, strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(12.dp))
                        Words(Mail.doing.ifEmpty { "Starting" }, 13, K.Soft, modifier = Modifier.weight(1f))
                        Button("Stop", icon = MailIcons.STOP) { MailWorker.stop(context) }
                    }
                    Spacer(Modifier.height(6.dp))
                    Meter(Mail.fraction, K.KueBlue, 8)
                } else
                    Button(
                        if (Mail.years.isEmpty()) "Read Gmail and bring mail out" else "Bring mail out",
                        main = true,
                        icon = MailIcons.MAIL,
                    ) {
                        MailWorker.start(context)
                    }
                Spacer(Modifier.height(4.dp))
                KueSettings.Toggle(
                    "Copy each finished year to the backup place",
                    "As one mail file per year that Thunderbird and other mail programs open.",
                    Mail.copyByItself,
                    look,
                ) {
                    Mail.chooseCopyByItself(it)
                }
            }
            if (Mail.years.isNotEmpty()) {
                item("sum") {
                    val gmail = Mail.years.sumOf { it.gmail }
                    val gb = Mail.years.sumOf { it.gmailBytes }
                    val phone = Mail.years.sumOf { it.onPhone }
                    KueSettings.GroupLabel("Years", look, Modifier.padding(top = 12.dp, bottom = 4.dp))
                    Words("In Gmail: " + Mail.line(gmail, gb) + " · on this phone: " + "%,d".format(phone), 13, K.Soft)
                    val freeable = Mail.years.filter { it.safe && it.copied && it.gmail > 0 }
                    if (freeable.size > 1 && !Mail.running) {
                        if (!all) Button("Free up every safe year in Gmail", main = true) { all = true }
                        else
                            Confirm(
                                "Move " +
                                    "%,d".format(freeable.sumOf { it.gmail }) +
                                    " emails from " +
                                    freeable.size +
                                    " years to Gmail's bin? Gmail deletes them for good after 30 days.",
                                onYes = {
                                    all = false
                                    scope.launch { for (y in freeable) Work.told = Mail.freeYear(context, y.year) }
                                },
                                onNo = { all = false },
                            )
                    }
                }
                items(Mail.years.sortedByDescending { it.year }, key = { "y" + it.year }) { y ->
                    Box(glides()) {
                        YearRow(
                            y,
                            asking == y.year,
                            onAsk = { asking = y.year },
                            onNo = { asking = null },
                            onYes = {
                                asking = null
                                scope.launch { Work.told = Mail.freeYear(context, y.year) }
                            },
                        )
                    }
                }
            }
            item("search") {
                KueSettings.GroupLabel("Search your mail", look, Modifier.padding(top = 16.dp, bottom = 6.dp))
                Row(
                    Modifier.field(look, KueSettings.FIELD_ROW),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    KueSettings.Icon(KueSettings.Icons.SEARCH, 20.dp, K.Soft)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (words.isEmpty())
                            Words("Words, a name, a year, \"attachment\"", 15, K.Soft.copy(alpha = 0.6f))
                        BasicTextField(
                            words,
                            { words = it },
                            singleLine = true,
                            textStyle = TextStyle(color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins),
                            cursorBrush = SolidColor(K.Accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (words.isNotEmpty()) KueSettings.Clear(look) { words = "" }
                }
                Spacer(Modifier.height(6.dp))
                if (hits.isEmpty())
                    Words(
                        if (Mail.years.none { it.onPhone > 0 }) "Mail shows here once it's on the phone."
                        else "Nothing found.",
                        13,
                        K.Soft,
                    )
            }
            items(hits, key = { "m" + it.id }) { h -> Box(glides()) { HitRow(h) { onOpen(h) } } }
            item("end") { Spacer(Modifier.height(24.dp)) }
        }
    }

    /** One year: how much Gmail has, where it is now, and Free up once it is safe in two places. */
    @Composable
    private fun YearRow(y: MailYear, asking: Boolean, onAsk: () -> Unit, onNo: () -> Unit, onYes: () -> Unit) {
        val state =
            when {
                y.gmail == 0 && y.binned > 0 -> "Moved to Gmail's bin"
                y.safe && y.copied -> "Safe in two places"
                y.safe -> "On this phone · not copied yet"
                y.onPhone > 0 -> "On this phone: " + "%,d".format(y.onPhone) + " of " + "%,d".format(y.gmail)
                else -> "In Gmail only"
            }
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words(y.year.toString(), 17, bold = true, modifier = Modifier.width(64.dp))
                Column(Modifier.weight(1f)) {
                    Words(
                        if (y.gmail > 0) Mail.line(y.gmail, y.gmailBytes)
                        else "%,d".format(y.onPhone) + " emails archived",
                        15,
                    )
                    Words(state, 13, if (y.safe && y.copied) K.KueBlue else K.Soft)
                }
                if (y.safe && y.copied && y.gmail > 0 && !asking && !Mail.running)
                    Button("Free up", main = true, onClick = onAsk)
            }
            if (asking)
                Confirm(
                    "Move " +
                        "%,d".format(y.gmail) +
                        " emails from ${y.year} to Gmail's bin? Gmail deletes them for good after 30 days.",
                    onYes,
                    onNo,
                )
        }
    }

    /** Asked in place, no pop-up: the one question before mail leaves Gmail. */
    @Composable
    private fun Confirm(question: String, onYes: () -> Unit, onNo: () -> Unit) {
        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
            Words(question, 15)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Move to Gmail's bin", main = true, onClick = onYes)
                Button("Not now", onClick = onNo)
            }
        }
    }

    private val day = SimpleDateFormat("d MMM yyyy", Locale.UK)

    @Composable
    private fun HitRow(h: MailHit, onClick: () -> Unit) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Words(
                    h.from.substringBefore(" <").ifEmpty { "(no sender)" },
                    15,
                    bold = true,
                    modifier = Modifier.weight(1f),
                )
                if (h.attachments > 0) {
                    KueSettings.Icon(MailIcons.CLIP, 16.dp, K.Soft)
                    Spacer(Modifier.width(6.dp))
                }
                Words(day.format(Date(h.date)), 12, K.Soft)
            }
            Words(h.subject.ifEmpty { "(no subject)" }, 15)
            if (h.snippet.isNotEmpty()) Words(h.snippet, 13, K.Soft)
        }
    }

    /** One archived email: who, when, its words or page, its attachments, and putting it back in Gmail. */
    @Composable
    fun Open(hit: MailHit, onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        var loaded by
            remember(hit.path) {
                mutableStateOf<Triple<MimeMessage, Pair<String, Boolean>, List<Part>>?>(null)
            }
        var pictures by remember(hit.path) { mutableStateOf(false) }
        var failed by remember(hit.path) { mutableStateOf(false) }
        LaunchedEffect(hit.path) {
            loaded =
                withContext(Dispatchers.IO) {
                    runCatching {
                        val m = MailRead.open(File(hit.path))
                        Triple(m, MailRead.body(m), MailRead.attachments(m))
                    }
                        .getOrNull()
                }
            failed = loaded == null
        }
        Column(Modifier.fillMaxSize()) {
            Title(hit.subject.ifEmpty { "(no subject)" }, onBack, form = true)
            Column(
                Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Words(hit.from, 15, bold = true)
                if (hit.to.isNotEmpty()) Words("To " + hit.to, 13, K.Soft)
                Words(SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.UK).format(Date(hit.date)), 13, K.Soft)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button("Put back in Gmail") {
                        scope.launch {
                            Work.told =
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        Mail.archive()?.putBack(File(hit.path))
                                        "Put back in Gmail's inbox."
                                    }
                                        .getOrElse { "Gmail couldn't be reached." }
                                }
                        }
                    }
                    Button("Share") { share(context, File(hit.path), "message/rfc822") }
                }
            }
            val l = loaded
            if (l == null) {
                if (failed) Words("This email couldn't be read.", 15, K.Soft, modifier = Modifier.padding(16.dp))
                else
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp), color = K.KueBlue, strokeWidth = 2.5.dp)
                    }
                return@Column
            }
            val (_, body, files) = l
            if (files.isNotEmpty())
                Column(Modifier.padding(horizontal = 16.dp)) {
                    for (p in files) {
                        val name = runCatching {
                            MimeUtility.decodeText(p.fileName)
                        }
                            .getOrDefault("attachment")
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable {
                                scope.launch {
                                    val f =
                                        withContext(Dispatchers.IO) {
                                            runCatching {
                                                val dir = File(context.cacheDir, "open").apply { mkdirs() }
                                                File(dir, name.replace(Regex("[\\\\/:*?\"<>|]"), "_")).also { out ->
                                                    p.inputStream.use { i ->
                                                        out.outputStream().use { o -> i.copyTo(o) }
                                                    }
                                                }
                                            }
                                                .getOrNull()
                                        }
                                    if (f != null)
                                        open(
                                            context,
                                            f,
                                            runCatching { p.contentType.substringBefore(';').lowercase() }
                                                .getOrDefault("*/*"),
                                        )
                                }
                            },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            KueSettings.Icon(MailIcons.CLIP, 18.dp, K.KueBlue)
                            Spacer(Modifier.width(10.dp))
                            Words(name, 15, K.KueBlue)
                        }
                    }
                }
            if (body.second && !pictures)
                Row(Modifier.padding(horizontal = 16.dp)) { Button("Show pictures") { pictures = true } }
            if (body.second) {
                AndroidView(
                    factory = { c ->
                        WebView(c).apply {
                            settings.javaScriptEnabled = false
                            settings.allowFileAccess = false
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.builtInZoomControls = true
                            settings.displayZoomControls = false
                            setBackgroundColor(android.graphics.Color.WHITE)
                        }
                    },
                    update = { w ->
                        // Pictures from the web stay off until asked: they tell the sender the email was opened.
                        w.settings.blockNetworkImage = !pictures
                        w.settings.blockNetworkLoads = !pictures
                        w.loadDataWithBaseURL(null, body.first, "text/html", "utf-8", null)
                    },
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(top = 6.dp),
                )
            } else {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Text(body.first, color = K.Ink, fontSize = 15.sp, fontFamily = K.Poppins)
                }
            }
        }
    }

    private fun uriFor(context: Context, f: File): Uri {
        val dir = File(context.cacheDir, "open").apply { mkdirs() }
        val inOpen = if (f.parentFile == dir) f else File(dir, f.name).also { f.copyTo(it, overwrite = true) }
        return FileProvider.getUriForFile(context, context.packageName + ".files", inOpen)
    }

    private fun open(context: Context, f: File, mime: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(uriFor(context, f), mime)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
            .onFailure { Work.problem = "No app on this phone opens that kind of file." }
    }

    private fun share(context: Context, f: File, mime: String) {
        runCatching {
            val send =
                Intent(Intent.ACTION_SEND)
                    .setType(mime)
                    .putExtra(Intent.EXTRA_STREAM, uriFor(context, f))
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }
}
