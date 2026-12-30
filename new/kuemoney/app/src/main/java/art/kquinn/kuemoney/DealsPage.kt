// v2026.12.30
package art.kquinn.kuemoney

import android.net.Uri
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import kotlin.math.abs
import kotlinx.coroutines.launch

object DealsPage {
    @Composable
    fun Show(onOpen: (Screen) -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val look = K.look
        val today = LocalDate.now()
        var shop by rememberSaveable { mutableStateOf("") }
        var checking by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            Parts.Hero {
                Words("Discount codes", 20, bold = true)
                Words("Search before you pay. Opens in your browser; KueMoney sends nothing.", 13, K.Soft)
                Spacer(Modifier.height(10.dp))
                Bits.Field("Shop", shop, "Argos") { shop = it.take(40) }
                val shops = Deals.topShops(Books.txns.toList(), today)
                if (shops.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Words("Where you spend most", 12, K.Soft)
                    Spacer(Modifier.height(4.dp))
                    FlowRow(
                        Modifier,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (s in shops) KueSettings.SubChip(s, s.equals(shop, ignoreCase = true), look) { shop = s }
                    }
                }
                if (shop.isNotBlank())
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        for ((label, url) in Deals.codeSearches(shop)) Button(
                            label,
                            main = label == "Search the web",
                            icon = KueSettings.Icons.SEARCH,
                        ) {
                            Parts.open(context, url)
                        }
                    }
            }

            val watches = Books.watches.toList()
            KueSettings.GroupLabel("Price watch", look, Modifier.padding(top = 16.dp, bottom = 4.dp))
            if (watches.isEmpty())
                Words(
                    "Watch something you want to buy: KueMoney checks its price each day and tells you when it drops. Share a product page to KueMoney from your browser or a shop's app, or add its link here.",
                    13,
                    K.Soft,
                )
            for (w in watches) {
                val now = w.prices.lastOrNull()?.pence
                val first = w.prices.firstOrNull()?.pence
                val low = Prices.lowest(w)
                val detail =
                    listOfNotNull(
                            if (now != null && first != null && now != first)
                                (if (now < first) "down " else "up ") + Sums.money(abs(now - first))
                            else null,
                            if (low != null && now != null && low < now) "lowest " + Sums.money(low) else null,
                            if (w.target > 0) "want " + Sums.money(w.target) else null,
                            w.problem.ifEmpty { null },
                        )
                        .joinToString(" · ")
                        .ifEmpty {
                            if (w.lastTried.isEmpty()) "Not checked yet"
                            else "Checked " + Sums.inWords(Sums.daysTo(w.lastTried, today))
                        }
                Parts.Item(
                    MoreIcons.TAG,
                    w.name,
                    detail,
                    now?.let { Sums.money(it) } ?: "?",
                    detailColour =
                        if (w.problem.isNotEmpty()) K.Accent
                        else if (now != null && first != null && now < first) Parts.Good else K.Soft,
                    rightColour = if (w.target > 0 && now != null && now <= w.target) Parts.Good else K.Ink,
                ) {
                    onOpen(Screen.WatchEdit(w.id, ""))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Button("Watch something", icon = KueSettings.Icons.PLUS) { onOpen(Screen.WatchEdit("", "")) }
                if (watches.isNotEmpty() && !checking)
                    Button("Check now", icon = KueSettings.Icons.EYE) {
                        checking = true
                        scope.launch {
                            Money.told = PriceWatch.checkAll(context, tell = false)
                            checking = false
                        }
                    }
            }
            if (checking) Working("Checking prices…")
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** One watched item. A new one when [id] is blank; [shared] is a link shared to KueMoney. */
object WatchPage {
    @Composable
    fun Show(id: String, shared: String, onBack: () -> Unit) {
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        val old = Books.watches.firstOrNull { it.id == id }
        var url by rememberSaveable { mutableStateOf(old?.url ?: shared) }
        var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
        var target by rememberSaveable { mutableStateOf(Parts.typed(old?.target ?: 0)) }
        var price by rememberSaveable { mutableStateOf(Parts.typed(old?.prices?.lastOrNull()?.pence ?: 0)) }
        var reading by rememberSaveable { mutableStateOf(false) }
        var said by rememberSaveable { mutableStateOf("") }

        fun readPage() {
            val u = Sums.site(url)
            if (u.isEmpty()) {
                said = "Add the page's link first."
                return
            }
            reading = true
            said = ""
            scope.launch {
                val (p, title, problem) = PriceWatch.fetch(u)
                reading = false
                if (name.isBlank() && title.isNotEmpty()) name = title.take(60)
                if (p != null) price = Parts.typed(p) else said = problem + ". Type the price in below."
            }
        }
        // A shared link is read straight away.
        LaunchedEffect(Unit) { if (old == null && shared.isNotEmpty()) readPage() }

        Column(Modifier.fillMaxSize()) {
            Title(if (old == null) "Watch a price" else old.name, onBack, form = true)
            Column(
                Modifier.fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (old != null && old.prices.size >= 2) {
                    val ps = old.prices.map { it.pence }
                    Parts.Chart(ps, ps.min(), ps.max(), Parts.Good)
                    Words(
                        Sums.nice(old.prices.first().day) +
                            " to " +
                            Sums.nice(old.prices.last().day) +
                            " · lowest " +
                            Sums.money(ps.min()) +
                            ", highest " +
                            Sums.money(ps.max()),
                        12,
                        K.Soft,
                    )
                }
                Bits.Field("Link to the product page", url, "argos.co.uk/product/…") { url = it.take(500).trim() }
                if (!reading) Button("Read the price from the page", icon = KueSettings.Icons.EYE) { readPage() }
                else Working("Reading the page…")
                Bits.Field("Name", name, "Kettle") { name = it.take(60) }
                Bits.Field("Price now", price, Sums.money(3999), number = true) { price = it.take(12) }
                Bits.Field("Tell me at or below (optional)", target, Sums.money(2999), number = true) {
                    target = it.take(12)
                }
                if (said.isNotEmpty()) Words(said, 15, K.Accent)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Button("Save", main = true, icon = MoneyIcons.TICK) {
                        val p = Sums.pence(price)
                        val t = Sums.pence(target)
                        when {
                            name.isBlank() -> said = "Give it a name."
                            p == null || t == null -> said = "One of the sums isn't money."
                            else -> {
                                val base = old ?: Watch(id = Books.newId())
                                val today = LocalDate.now().toString()
                                val prices =
                                    if (p > 0 && base.prices.lastOrNull()?.pence != p)
                                        base.prices + PricePoint(today, p)
                                    else base.prices
                                Books.putWatch(
                                    base.copy(
                                        name = name.trim(),
                                        url = Sums.site(url),
                                        target = t,
                                        prices = prices,
                                        lastTried = if (p > 0) today else base.lastTried,
                                    )
                                )
                                if (Books.choices.watchDaily) PriceWatch.schedule(context)
                                Money.told = name.trim() + " watched."
                                onBack()
                            }
                        }
                    }
                    Button("Not now", onClick = onBack)
                }
                if (old != null) {
                    KueSettings.GroupLabel("This item", K.look, Modifier.padding(top = 8.dp))
                    if (old.url.isNotEmpty())
                        Button("Open the page", icon = KueSettings.Icons.OPEN) { Parts.open(context, old.url) }
                    Button("Compare prices", icon = KueSettings.Icons.SEARCH) {
                        Parts.open(context, Deals.compare(old.name))
                    }
                    Button("Search for discount codes", icon = MoreIcons.TAG) {
                        val host = runCatching {
                            Uri.parse(old.url).host?.removePrefix("www.")?.substringBefore('.')
                        }
                            .getOrNull()
                        Parts.open(
                            context,
                            Deals.codeSearches(host?.takeIf { it.isNotEmpty() } ?: old.name).first().second,
                        )
                    }
                    Button("Stop watching", icon = KueSettings.Icons.BIN) {
                        Books.watches.removeAll { it.id == old.id }
                        Books.saveWatches()
                        Money.told = old.name + " removed."
                        onBack()
                    }
                }
            }
        }
    }
}
