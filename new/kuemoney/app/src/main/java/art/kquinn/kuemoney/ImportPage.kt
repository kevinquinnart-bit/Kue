// v2026.12.30.2
package art.kquinn.kuemoney

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Statements read and waiting to be checked before they are brought in. */
object Importing {
    var list by mutableStateOf<List<Txn>>(emptyList())
        private set

    /** The file's name, or how many there were. */
    var name by mutableStateOf("")
        private set

    /** Whose statement it is, as far as that can be told. */
    var account by mutableStateOf("")
        private set

    /** What the balances printed on a PDF say of the reading. Null for a file made to be read, such as a CSV. */
    var adds by mutableStateOf<Boolean?>(null)
        private set

    /** Reading now. */
    var busy by mutableStateOf(false)
        private set

    /** Why nothing could be read, or how many of several files couldn't be; blank when all is well. */
    var why by mutableStateOf("")
        private set

    /** PDFs that need their password. */
    var locked by mutableStateOf<List<Uri>>(emptyList())
        private set

    /** What a file can be: its kind in Android's words. Banks give a CSV several, and some the one for any file. */
    val kinds =
        arrayOf(
            "application/pdf",
            "text/*",
            "application/csv",
            "application/vnd.ms-excel",
            "application/x-ofx",
            "application/vnd.intu.qfx",
            "application/qif",
            "application/octet-stream",
        )

    private val scope = MainScope()
    private var job: Job? = null

    fun clear() {
        job?.cancel()
        job = null
        busy = false
        why = ""
        list = emptyList()
        locked = emptyList()
        name = ""
        account = ""
        adds = null
    }

    /** A bank's file as text: UTF-8, or the older Windows kind some banks still use (where £ is one byte). */
    fun text(bytes: ByteArray): String = runCatching {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }
        .getOrElse { String(bytes, charset("windows-1252")) }

    /** What was in a file. [bank]: whose it says it is. [picture]: a PDF with no words in it. */
    private class Read(
        val txns: List<Txn>,
        val adds: Boolean? = null,
        val bank: String = "",
        val picture: Boolean = false,
    )

    private fun read(context: Context, bytes: ByteArray, password: String): Read {
        val turned = Books.area.code == "US"
        val learned = Books.choices.learned
        if (bytes.take(1024).toByteArray().decodeToString().contains("%PDF")) {
            val pages = PdfWords.read(context, bytes, password)
            val s = Statements.read(pages, monthFirst = turned, learned = learned)
            Report.note("statement: ${pages.size} pages, ${s.txns.size} entries, ${s.proved} proved")
            val bank = pages.firstOrNull()?.let { Banks.whose(it, Books.area) }?.name ?: ""
            return Read(s.txns, s.adds, bank, pages.all { it.isEmpty() })
        }
        val text = text(bytes)
        return when {
            BankFiles.isOfx(text) -> Read(BankFiles.ofx(text, learned))
            BankFiles.isQif(text) -> Read(BankFiles.qif(text, learned, turned))
            else -> Read(Csv.read(text, learned = learned, monthFirst = turned, money = Books.area.money))
        }
    }

    /**
     * Reads the picked or shared files, one or several, and leaves what was in them, or why nothing was, for the page
     * to show. It goes on whatever page is open meanwhile. [whose]: the bank they are from, when that is known.
     */
    fun open(context: Context, uris: List<Uri>, whose: String = "", password: String = "") {
        clear()
        busy = true
        job = scope.launch {
            readAll(context.applicationContext, uris, whose, password)
            if (password.isNotEmpty() && locked.isNotEmpty()) why = "That isn't its password."
            busy = false
        }
    }

    private suspend fun readAll(context: Context, uris: List<Uri>, whose: String, password: String) {
        val found = ArrayList<Txn>()
        val shut = ArrayList<Uri>()
        val sums = ArrayList<Boolean?>()
        var bank = ""
        val not = ArrayList<String>()
        withContext(Dispatchers.IO) {
            for (uri in uris) {
                try {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.atMost(20_000_000) } ?: continue
                    val got = read(context, bytes, password)
                    found += Csv.fresh(got.txns, found)
                    if (got.txns.isNotEmpty()) sums += got.adds
                    if (bank.isEmpty()) bank = got.bank
                    if (got.txns.isEmpty()) not += nothing(got)
                } catch (e: PdfWords.Locked) {
                    shut += uri
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Report.note("statement not read: " + e.javaClass.simpleName)
                    not += "That file couldn't be opened."
                }
            }
        }
        val label = if (uris.size == 1) label(context, uris[0]) else uris.size.toString() + " files"
        list = found.sortedBy { it.day }
        locked = shut
        name = label
        account = whose.ifEmpty { Banks.named(label, Books.area)?.name ?: bank }
        adds = if (sums.all { it == null }) null else sums.all { it != false }
        val left = not.size + shut.size
        why =
            when {
                found.isEmpty() && shut.isEmpty() -> not.firstOrNull() ?: "Nothing could be read from that."
                found.isNotEmpty() && left > 0 ->
                    "$left of them couldn't be read. Try " + (if (left == 1) "it" else "them") + " one at a time."
                else -> ""
            }
    }

    private fun nothing(got: Read): String =
        when {
            got.adds == null -> "No money movements found in that file. It has to be a statement: PDF, CSV, OFX or QIF."
            !PdfWords.can() -> "This phone can't read a PDF. Choose CSV in the bank's app or website instead."
            got.picture -> "That PDF is a picture of a statement, with no words in it. Choose the bank's own PDF."
            else -> "No list of payments found in that PDF."
        }

    private fun label(context: Context, uri: Uri): String =
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }
            .getOrNull() ?: "Statement"

    private fun InputStream.atMost(max: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        while (out.size() < max) {
            val n = read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** The phone's own file picker, for one statement or several; [onPicked] shows the page they are read on. */
    @Composable
    fun picker(whose: String = "", onPicked: () -> Unit): ManagedActivityResultLauncher<Array<String>, List<Uri>> {
        val context = LocalContext.current
        return rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                open(context, uris, whose)
                onPicked()
            }
        }
    }
}

/** The statement, checked before it's brought in. */
object ImportPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val list = Importing.list
        var account by rememberSaveable(Importing.name) { mutableStateOf(Importing.account) }
        var flip by rememberSaveable(Importing.name) { mutableStateOf(false) }
        // PayPal's and Curve's files say whose they are, and which way the money went.
        val told = remember(list) { list.mapNotNull { Passing.wallet(it) }.distinct() }
        val all = told.isNotEmpty() && list.all { it.account.isNotEmpty() }
        val shown = list.map {
            when {
                it.account.isNotEmpty() -> it
                flip ->
                    it.copy(
                        pence = -it.pence,
                        category = Cats.guess(it.text, -it.pence, Books.choices.learned),
                        account = account.trim(),
                    )
                else -> it.copy(account = account.trim())
            }
        }
        val moved = shown.filter { it.text != Passing.MOVED }
        val fresh = remember(shown) { Csv.fresh(shown, Books.txns.toList()) }
        Column(Modifier.fillMaxSize()) {
            Title("Bring in a statement", onBack)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (Importing.busy) {
                    Working("Reading it…")
                    return@Column
                }
                if (list.isEmpty()) {
                    if (Importing.locked.isEmpty()) Nothing() else Password()
                    return@Column
                }
                Words(Importing.name, 13, K.Soft)
                if (Importing.why.isNotEmpty()) Words(Importing.why, 13, KueSettings.Warn)
                Parts.Hero {
                    Words(list.size.toString() + if (list.size == 1) " entry" else " entries", 20, bold = true)
                    Words(Sums.nice(list.first().day) + " to " + Sums.nice(list.last().day), 13, K.Soft)
                    Spacer(Modifier.height(6.dp))
                    Parts.Line("Money out", Sums.money(moved.filter { it.pence < 0 }.sumOf { -it.pence }))
                    Parts.Line("Money in", Sums.money(moved.filter { it.pence > 0 }.sumOf { it.pence }), Parts.Good)
                    if (fresh.size < list.size) Parts.Line("Already in KueMoney", (list.size - fresh.size).toString())
                    when (Importing.adds) {
                        true -> Words("Adds up to the statement's own balances.", 13, Parts.Good)
                        false ->
                            Words("Couldn't be checked against its balances. Look it over first.", 13, KueSettings.Warn)
                        null -> {}
                    }
                }
                if (told.isNotEmpty())
                    Words(
                        "From " +
                            Accounts.inWords(told) +
                            ". A payment your bank tells of too is counted once, with the shop's name.",
                        13,
                        K.Soft,
                    )
                if (!all) Whose(account) { account = it }
                KueSettings.GroupLabel("What was read", K.look)
                Column {
                    for (t in shown.takeLast(if (Importing.adds == false) 200 else 4).reversed()) Parts.Item(
                        null,
                        Hunter.nice(t.text),
                        Sums.nice(t.day) + " · " + t.category,
                        (if (t.pence > 0) "+" else "") + Sums.money(abs(t.pence)),
                        rightColour = if (t.pence > 0) Parts.Good else K.Ink,
                    )
                }
                if (Importing.adds != true && !all)
                    KueSettings.Toggle(
                        "Swap money in and out",
                        "Some credit card files show spending as plus. Turn this on if the sums above look the wrong way round.",
                        flip,
                        K.look,
                    ) {
                        flip = it
                    }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button("Bring in " + fresh.size, main = true, icon = MoneyIcons.TICK) {
                        val (n, both) = Books.addTxns(shown)
                        Importing.clear()
                        Money.told =
                            when {
                                n == 0 -> "Nothing new in it."
                                both == 0 -> "$n brought in."
                                else -> "$n brought in. $both were known from both sides and count once."
                            }
                        onBack()
                    }
                    Button("Not now") {
                        Importing.clear()
                        onBack()
                    }
                }
            }
        }
    }

    /** Whose statement it is: the banks on this phone, one tap each, or any other typed in. */
    @Composable
    private fun Whose(account: String, onPick: (String) -> Unit) {
        val context = LocalContext.current
        var here by remember { mutableStateOf(emptyList<Bank>()) }
        LaunchedEffect(Unit) {
            here = withContext(Dispatchers.IO) { Banks.onPhone(context, Books.area) }.filter { !it.isWallet }
        }
        Column {
            Bits.Field("Whose statement is it?", account, "Barclays") { onPick(it.take(40)) }
            if (here.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (b in here) KueSettings.SubChip(b.name, b.name == account, K.look) { onPick(b.name) }
                }
            }
        }
    }

    /** Why there is nothing to bring in, and another go. */
    @Composable
    private fun Nothing() {
        val pick = Importing.picker(Importing.account) {}
        Words(Importing.why.ifEmpty { "Nothing to bring in." }, 15)
        Button("Choose a statement", main = true, icon = KueSettings.Icons.DOCUMENT) {
            Lock.expectAway()
            pick.launch(Importing.kinds)
        }
    }

    /** A statement locked by the bank: the password is only used to open it and isn't kept. */
    @Composable
    private fun Password() {
        val context = LocalContext.current
        var password by remember { mutableStateOf("") }
        Words("This statement is locked. Its password is only used to open it.", 15)
        Parts.Password("The statement's password", password) { password = it.take(64) }
        if (Importing.why.isNotEmpty()) Words(Importing.why, 13, KueSettings.Warn)
        Button("Open it", main = true, icon = KueSettings.Icons.LOCK) {
            if (password.isNotEmpty()) Importing.open(context, Importing.locked, Importing.account, password)
        }
    }
}
