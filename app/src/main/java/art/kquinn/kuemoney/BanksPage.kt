// v2026.12.30.3
package art.kquinn.kuemoney

import android.content.Context
import android.os.Build
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.compose.LifecycleResumeEffect
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A bank as the pages show it: a listed one, or an app the person chose ([bank] null). [app]: the one on this phone.
 */
data class Account(val name: String, val app: String?, val bank: Bank?)

object Accounts {
    /** What is on this phone: the listed banks, then the apps chosen besides. */
    fun here(context: Context): List<Account> {
        val banks = Banks.onPhone(context, Books.area).map { Account(it.name, Banks.app(context, it), it) }
        val others =
            Books.choices.useApps
                .filter { Banks.forApp(it) == null && Banks.onPhone(context, it) }
                .map { Account(NoticeListener.appName(context, it), it, null) }
        return banks + others.sortedBy { it.name.lowercase() }
    }

    /** The movements from an account, newest first: by the app that told of them, or the name on a statement. */
    fun from(a: Account): List<Txn> =
        Books.txns
            .filter { t ->
                (a.app != null && t.app == a.app) ||
                    (t.account.isNotEmpty() && t.account.equals(a.name, ignoreCase = true))
            }
            .sortedWith(compareByDescending<Txn> { it.day }.thenByDescending { it.at })

    /** "Barclays, Monzo and Starling Bank". */
    fun inWords(names: List<String>, last: String = "and"): String =
        if (names.size < 2) names.joinToString() else names.dropLast(1).joinToString(", ") + " $last " + names.last()
}

/** The accounts on this phone, looked for again each time the page comes back (an app can be put on meanwhile). */
@Composable
internal fun accountsHere(): List<Account>? {
    val context = LocalContext.current
    var back by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        back++
        onPauseOrDispose {}
    }
    val found by
        produceState<List<Account>?>(null, back, Books.area, Books.choices.useApps) {
            value = withContext(Dispatchers.IO) { Accounts.here(context) }
        }
    return found
}

/** An app's own icon, as the phone has it; the drawn bank where there is no app. */
@Composable
internal fun AppIcon(app: String?, size: Dp) {
    val context = LocalContext.current
    val picture by
        produceState<ImageBitmap?>(null, app) {
            value = app?.let { a ->
                withContext(Dispatchers.IO) { Banks.icon(context, a)?.toBitmap(144, 144)?.asImageBitmap() }
            }
        }
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        val p = picture
        if (p != null) Image(p, contentDescription = null, modifier = Modifier.size(size))
        else if (app == null) KueSettings.Icon(MoneyIcons.BANK, 22.dp, K.KueBlue)
    }
}

/** Notification access: what it is for, and the way to it. Nothing once it is allowed. */
@Composable
internal fun ReadThem(names: List<String>) {
    val context = LocalContext.current
    var back by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        back++
        onPauseOrDispose {}
    }
    var tried by rememberSaveable { mutableStateOf(false) }
    val allowed = remember(back) { NoticeListener.allowed(context) }
    if (allowed) return
    Column {
        Button("Read their notifications", main = true, icon = MoreIcons.BELL) {
            tried = true
            Lock.expectAway()
            NoticeListener.openSettings(context)
        }
        Words(
            "Then each payment goes in as " +
                (if (names.isEmpty()) "your bank" else Accounts.inWords(names, "or")) +
                " tells you of it. Android lets KueMoney see every app's notifications; those not about money " +
                "are passed over. Nothing leaves this phone.",
            13,
            K.Soft,
        )
        // An app that no store put on is refused at first, and only then does Android offer the way round it.
        if (tried && Build.VERSION.SDK_INT >= 33) {
            Words(
                "Did Android say it's a restricted setting? In KueMoney's App info tap the three dots at the top, then " +
                    "Allow restricted settings. Then try again.",
                13,
                KueSettings.Warn,
                modifier = Modifier.padding(top = 8.dp),
            )
            Button("Open KueMoney's App info", icon = KueSettings.Icons.OPEN) {
                Lock.expectAway()
                NoticeListener.openAppInfo(context)
            }
        }
    }
}

/** Notifications Android kept from KueMoney, which would otherwise be payments missing without a word. */
@Composable
internal fun Hidden(app: String? = null) {
    val context = LocalContext.current
    val list = Books.choices.hidden.filter { app == null || it.substringBefore('|') == app }
    if (list.isEmpty()) return
    val from =
        list
            .groupBy { it.substringBefore('|') }
            .map { (a, all) ->
                NoticeListener.appName(context, a) + " " + Sums.nice(all.last().substringAfter('|'))
            }
    Column(Modifier.padding(top = 12.dp)) {
        Words(
            (if (list.size == 1) "Android hid a notification from KueMoney: "
            else "Android hid " + list.size + " notifications from KueMoney: ") + from.joinToString(", ") + ".",
            13,
            KueSettings.Warn,
        )
        Words(
            (if (list.size == 1) "It" else "Each") +
                " held a security code, or a number Android took for one. To have them all read, turn off Enhanced " +
                "notifications in Android's settings; other apps allowed to read notifications can then see your " +
                "codes too. Or bring in a statement for what was missed.",
            13,
            K.Soft,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Button("Open Android's settings", icon = KueSettings.Icons.OPEN) {
                Lock.expectAway()
                NoticeListener.openAllNotices(context)
            }
            Button("Got it") { Books.choose { it.copy(hidden = it.hidden - list.toSet()) } }
        }
    }
}

/** The banks on this phone, every other one of the country, and which country that is. */
object BanksPage {
    @Composable
    fun Show(onOpen: (Screen) -> Unit, onBack: () -> Unit) {
        val context = LocalContext.current
        val here = accountsHere()
        var others by rememberSaveable { mutableStateOf(false) }
        var places by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxSize()) {
            Title("Your banks", onBack)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                if (here == null) return@Column
                ReadThem(here.map { it.name })
                Hidden()
                KueSettings.GroupLabel("On this phone", K.look, Modifier.padding(top = 16.dp, bottom = 4.dp))
                if (here.isEmpty()) Words("No bank app KueMoney knows is on this phone.", 13, K.Soft)
                for (a in here) Known(a) { onOpen(Screen.Account(a.name, a.app, a.bank?.area)) }
                Button("Another app", icon = KueSettings.Icons.PLUS) { onOpen(Screen.Apps) }

                Spacer(Modifier.height(10.dp))
                val rest = Banks.of(Books.area).filter { b -> here.none { it.bank == b } }
                KueSettings.Flow(K.look) {
                    KueSettings.Section(
                        "Other banks in " + place(Books.area),
                        others,
                        K.look,
                        { others = !others },
                    ) {
                        Words("Not on this phone. A statement from any of them can still be brought in.", 13, K.Soft)
                        for (b in rest) Box(
                            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(
                                onClickLabel = b.name
                            ) {
                                onOpen(Screen.Account(b.name, null, b.area))
                            },
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            Words(b.name, 15)
                        }
                    }
                    KueSettings.FanOut(
                        "Where you bank",
                        Banks.areas.map { it.name },
                        Banks.areas.indexOf(Books.area),
                        places,
                        K.look,
                        { places = it },
                    ) { i ->
                        // The phone's own country is kept as such, so that the list follows a move to another.
                        val picked = Banks.areas[i]
                        Books.chooseArea(if (picked == Banks.here(context)) "" else picked.code)
                    }
                }
            }
        }
    }

    private fun place(a: Area) = if (a.code in setOf("GB", "US", "NL")) "the " + a.name else a.name

    @Composable
    private fun Known(a: Account, onClick: () -> Unit) {
        val last = remember(a, Books.txns.size) { Accounts.from(a).firstOrNull() }
        val out = a.app != null && !Books.reads(a.app)
        val linked = a.name == Starling.NAME && Starling.on
        Parts.Item(
            null,
            a.name,
            when {
                a.name == Starling.NAME && !linked -> "Can be linked straight to the bank: tap to see how"
                linked && last == null -> "Linked"
                linked && last != null ->
                    "Linked · " + Hunter.nice(last.text) + ", " + Sums.inWords(Sums.daysTo(last.day))
                out -> "Left out"
                last == null -> "Nothing from it yet"
                else -> Hunter.nice(last.text) + ", " + Sums.inWords(Sums.daysTo(last.day))
            },
            if (last != null && (linked || !out)) (if (last.pence > 0) "+" else "") + Sums.money(abs(last.pence))
            else "",
            rightColour = if (last != null && last.pence > 0) Parts.Good else K.Ink,
            lead = { AppIcon(a.app, 36.dp) },
            onClick = onClick,
        )
    }
}

/** One bank: whether its notifications are read, how to bring in what came before, and what has come from it. */
object AccountPage {
    @Composable
    fun Show(name: String, app: String?, area: String?, onOpen: (Screen) -> Unit, onBack: () -> Unit) {
        val context = LocalContext.current
        val bank =
            remember(name, area) {
                Banks.of(Books.area).firstOrNull { it.name == name && it.area == area } ?: app?.let { Banks.forApp(it) }
            }
        val steps = BankSteps.of(name)
        val pick = Importing.picker(name) { onOpen(Screen.Import) }
        Column(Modifier.fillMaxSize()) {
            Title(name, onBack)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp)
            ) {
                val linked = name == Starling.NAME && Starling.on
                if (name == Starling.NAME) StarlingPart()
                if (app != null && !linked) {
                    if (name == Starling.NAME) Or("Or read its notifications")
                    Reading(name, app)
                    Hidden(app)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(app, 24.dp)
                        Spacer(Modifier.width(10.dp))
                        Button("Open $name") {
                            Lock.expectAway()
                            if (!Banks.open(context, app)) Money.told = "Couldn't open it."
                        }
                    }
                    Words(
                        (steps?.notify?.ifEmpty { null }
                            ?: "In its settings, turn on notifications for payments, money in as well as out.") +
                            " A payment it doesn't notify can't be read.",
                        13,
                        K.Soft,
                    )
                    Button("Check Android lets its notifications through", icon = MoreIcons.BELL) {
                        Lock.expectAway()
                        NoticeListener.openNotices(context, app)
                    }
                }
                val file = steps?.file.orEmpty()
                if ((bank?.isWallet != true || file.isNotEmpty()) && !linked) {
                    KueSettings.GroupLabel("What came before", K.look, Modifier.padding(top = 16.dp, bottom = 4.dp))
                    Words(
                        when {
                            file.isNotEmpty() -> file
                            app != null ->
                                "In $name, open a statement, tap Share or Download, and choose KueMoney. Or pick one saved on this phone."
                            else -> "Download a statement from $name and pick it here."
                        },
                        13,
                        K.Soft,
                    )
                    if (!steps?.site.isNullOrEmpty())
                        Button("Open " + steps.site.removePrefix("https://www."), icon = KueSettings.Icons.OPEN) {
                            Lock.expectAway()
                            Parts.open(context, steps.site)
                        }
                    Button(
                        if (file.isEmpty()) "Choose a statement" else "Choose the file",
                        icon = KueSettings.Icons.DOCUMENT,
                    ) {
                        Lock.expectAway()
                        pick.launch(Importing.kinds)
                    }
                    if (file.isEmpty()) Words("PDF, CSV, OFX or QIF, one or several at once.", 12, K.Soft)
                    else
                        Words(
                            "A payment your bank tells of too is counted once, with the shop's name from $name.",
                            12,
                            K.Soft,
                        )
                }
                val from = remember(name, app, Books.txns.size) { Accounts.from(Account(name, app, bank)).take(30) }
                if (from.isNotEmpty()) {
                    KueSettings.GroupLabel("From $name", K.look, Modifier.padding(top = 16.dp, bottom = 4.dp))
                    for (t in from) Parts.Item(
                        null,
                        Hunter.nice(t.text),
                        Sums.nice(t.day) + " · " + t.category,
                        (if (t.pence > 0) "+" else "") + Sums.money(abs(t.pence)),
                        rightColour = if (t.pence > 0) Parts.Good else K.Ink,
                    ) {
                        onOpen(Screen.TxnEdit(t.id))
                    }
                }
            }
        }
    }

    @Composable
    private fun Or(what: String) = KueSettings.GroupLabel(what, K.look, Modifier.padding(top = 20.dp, bottom = 4.dp))

    /** The account read straight from Starling: how to make the token, or how the link is doing. */
    @Composable
    private fun StarlingPart() {
        val context = LocalContext.current
        val count = remember(Books.txns.size) { Books.txns.count { it.source == Starling.SOURCE } }
        KueSettings.GroupLabel("Straight from the bank", K.look, Modifier.padding(top = 4.dp, bottom = 4.dp))
        if (Starling.busy) {
            Working("Reading your account…")
            return
        }
        if (Starling.on) {
            Words("Linked. $count payments are from Starling itself.", 15)
            if (Starling.last > 0) Words("Last read " + ago(Starling.last) + ".", 13, K.Soft)
            if (Starling.problem.isNotEmpty()) Words(Starling.problem, 13, KueSettings.Warn)
            Words("It is read each time you open KueMoney, and when Starling notifies you of a payment.", 13, K.Soft)
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                Button("Read it now", main = true) { Starling.look(context, now = true) }
                Button("Unlink") { Starling.unlink(context) }
            }
            return
        }
        var token by rememberSaveable { mutableStateOf("") }
        Words(
            "Every payment in and out, with the shop's name, for the last three years. It is free and can only read: it " +
                "can't move money. About 5 minutes, once.",
            13,
            K.Soft,
        )
        Spacer(Modifier.height(8.dp))
        Words("1. Open Starling's page for developers and sign up.", 15)
        Button("Open " + Starling.PAGE.removePrefix("https://"), icon = KueSettings.Icons.OPEN) {
            Lock.expectAway()
            Parts.open(context, Starling.PAGE)
        }
        Words("2. Choose Personal Access and link your account. Say yes in the Starling app.", 15)
        Spacer(Modifier.height(8.dp))
        Words("3. Create a token with only these ticked:", 15)
        Words(Starling.rights.joinToString("\n"), 13, K.KueBlue)
        Spacer(Modifier.height(8.dp))
        Words("4. Copy it, come back and paste it here.", 15)
        Spacer(Modifier.height(8.dp))
        Parts.Password("Starling token", token) { token = it.take(4000) }
        if (Starling.problem.isNotEmpty()) Words(Starling.problem, 13, KueSettings.Warn)
        Button("Link Starling", main = true, icon = KueSettings.Icons.LOCK) {
            if (token.isNotBlank()) Starling.link(context, token)
        }
        Words("The token is kept locked on this phone, goes only to Starling, and isn't put in a backup.", 12, K.Soft)
    }

    private fun ago(at: Long): String {
        val minutes = (System.currentTimeMillis() - at) / 60_000
        return when {
            minutes < 1 -> "just now"
            minutes < 60 -> "$minutes min ago"
            minutes < 48 * 60 -> (minutes / 60).toString() + " h ago"
            else -> Sums.nice(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate().toString())
        }
    }

    @Composable
    private fun Reading(name: String, app: String) {
        val context = LocalContext.current
        if (!NoticeListener.allowed(context)) {
            ReadThem(listOf(name))
            return
        }
        KueSettings.Flow(K.look) {
            KueSettings.Toggle(
                "Read its notifications",
                "Each payment goes in as its notification comes.",
                Books.reads(app),
                K.look,
            ) { on ->
                if (on) Books.useApp(app) else Books.ignoreApp(app)
            }
        }
    }
}

/** Any app on the phone, for a bank that isn't listed. */
object AppsPage {
    @Composable
    fun Show(onBack: () -> Unit) {
        val context = LocalContext.current
        val apps by
            produceState(emptyList<Pair<String, String>>()) {
                value = withContext(Dispatchers.IO) { Banks.apps(context).filter { !Talk.isTalk(context, it.first) } }
            }
        var typed by rememberSaveable { mutableStateOf("") }
        val shown = apps.filter { typed.isBlank() || it.second.contains(typed.trim(), ignoreCase = true) }
        Column(Modifier.fillMaxSize()) {
            Title("Choose an app", onBack)
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                Words("One that notifies you of payments. Only notifications about money are used.", 13, K.Soft)
                Spacer(Modifier.height(8.dp))
                Bits.Field("Find it", typed, "Bank") { typed = it.take(40) }
            }
            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp).padding(top = 8.dp)) {
                items(shown, key = { it.first }) { (app, name) ->
                    Parts.Item(
                        null,
                        name,
                        if (Books.reads(app)) "Read already" else "",
                        lead = { AppIcon(app, 32.dp) },
                    ) {
                        Books.useApp(app)
                        Money.told = "$name is read from now on."
                        onBack()
                    }
                }
            }
        }
    }
}
