// v2026.12.30
package art.kquinn.kuemoney

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

/**
 * A Starling account read straight from the bank, with a token its owner makes on Starling's page for developers. The
 * token only reads: it is asked for with no right to pay, is kept locked on this phone and goes to Starling alone.
 */
object Starling {
    const val NAME = "Starling Bank"
    const val PAGE = "https://developer.starlingbank.com"

    /** What a token has to be allowed. The last is for bills paid from a Space, and can be left out. */
    val rights = listOf("account:read", "account-list:read", "transaction:read", "space:read")

    internal var host = "https://api.starlingbank.com"
    private val oldest = Duration.ofDays(3 * 365)
    private val year = Duration.ofDays(364)

    /** How far back each look goes: a payment can change for a while after it is made. */
    private val again = Duration.ofDays(21)

    var on by mutableStateOf(false)
        private set

    var busy by mutableStateOf(false)
        private set

    /** When it was last read (ms), 0 for never. */
    var last by mutableLongStateOf(0)
        private set

    /** What went wrong last time, in words; blank when nothing did. */
    var problem by mutableStateOf("")
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pending: Job? = null
    private val running = AtomicBoolean(false)

    private fun prefs(context: Context) = context.getSharedPreferences("starling", Context.MODE_PRIVATE)

    fun init(context: Context) {
        on = !Vault.read(context, "starling").isNullOrBlank()
        last = prefs(context).getLong("last", 0)
    }

    /** Tries a token, and keeps it when Starling takes it. The whole account comes in with it. */
    fun link(context: Context, token: String) {
        val c = context.applicationContext
        scope.launch {
            if (!read(c, token.filterNot { it.isWhitespace() }, 0)) return@launch
            Vault.write(c, "starling", token.filterNot { it.isWhitespace() })
            withContext(Dispatchers.Main) { on = true }
        }
    }

    /** Forgets the token. What it brought in stays. */
    fun unlink(context: Context) {
        pending?.cancel()
        Vault.write(context, "starling", "")
        prefs(context).edit().clear().apply()
        on = false
        last = 0
        problem = ""
    }

    /** Looks again when it has been a while, or [now]. */
    fun look(context: Context, now: Boolean = false) {
        if (!on || (!now && System.currentTimeMillis() - last < 5 * 60_000)) return
        val c = context.applicationContext
        scope.launch { Vault.read(c, "starling")?.let { read(c, it, last) } }
    }

    /** A few seconds from now: a notification says that something has moved. */
    fun soon(context: Context) {
        if (!on) return
        pending?.cancel()
        pending = scope.launch {
            delay(4000)
            look(context, now = true)
        }
    }

    private suspend fun read(context: Context, token: String, since: Long): Boolean {
        if (!running.compareAndSet(false, true)) return false
        withContext(Dispatchers.Main) { busy = true }
        val said = runCatching {
            val from = if (since > 0) Instant.ofEpochMilli(since).minus(again) else Instant.now().minus(oldest)
            val items = fetch(token, from, Instant.now().plusSeconds(60))
            withContext(Dispatchers.Main) { Books.fromBank(items.first, items.second) }
            Report.note("starling: ${items.first.size} read")
        }
        running.set(false)
        val why = said.exceptionOrNull()
        if (why != null) Report.note("starling: " + why.javaClass.simpleName + ((why as? Refused)?.code ?: ""))
        withContext(Dispatchers.Main) {
            busy = false
            problem =
                when {
                    why == null -> ""
                    why is Refused && why.code in setOf(401, 403) ->
                        "Starling didn't accept the token. Check it is copied whole and that " +
                            rights.take(3).joinToString(", ") +
                            " are ticked."
                    why is Refused -> "Starling couldn't answer just now (" + why.code + "). It is tried again later."
                    else -> "Starling couldn't be reached. It is tried again when KueMoney is next opened."
                }
            if (why == null) {
                last = System.currentTimeMillis()
                prefs(context).edit().putLong("last", last).apply()
            }
        }
        return why == null
    }

    private class Refused(val code: Int) : Exception()

    /** Every movement between two times, and the ids of those that came to nothing. */
    internal fun fetch(token: String, from: Instant, to: Instant): Pair<List<Txn>, Set<String>> {
        val good = ArrayList<Txn>()
        val void = HashSet<String>()
        for (account in ask(token, "/api/v2/accounts").list("accounts")) {
            if (account.text("currency") != Books.area.money) continue
            val id = account.text("accountUid")
            val made = runCatching { Instant.parse(account.text("createdAt")) }.getOrNull()
            for (part in listOf(account.text("defaultCategory")) + spaces(token, id)) {
                var start = if (made != null && made > from) made else from
                while (start < to) {
                    val end = minOf(start.plus(year), to)
                    val found =
                        ask(
                            token,
                            "/api/v2/feed/account/$id/category/$part/transactions-between",
                            "minTransactionTimestamp" to start.toString(),
                            "maxTransactionTimestamp" to end.toString(),
                        )
                    for (item in found.list("feedItems")) txn(item)?.let { good += it } ?: run { void += key(item) }
                    start = end
                }
            }
        }
        return good.distinctBy { it.id } to void
    }

    /** The account's Spaces, which bills can be paid from. None when the token may not read them. */
    private fun spaces(token: String, account: String): List<String> =
        try {
            val all = ask(token, "/api/v2/account/$account/spaces")
            (all.list("savingsGoals").map { it.text("savingsGoalUid") } +
                    all.list("spendingSpaces").map { it.text("spaceUid") })
                .filter { it.isNotEmpty() }
        } catch (e: Refused) {
            if (e.code == 429) throw e
            emptyList()
        }

    private fun key(item: JsonObject) = "starling:" + item.text("feedItemUid")

    /** One line of the account; null for one that didn't go through, a card check of nothing, or a move to a Space. */
    internal fun txn(item: JsonObject): Txn? {
        if (item.text("status") !in setOf("SETTLED", "PENDING", "REFUNDED")) return null
        if (item.text("source") == "INTERNAL_TRANSFER" || item.text("counterPartyType") == "CATEGORY") return null
        val pence = item.getAsJsonObject("amount")?.get("minorUnits")?.asLong ?: return null
        val time = runCatching { Instant.parse(item.text("transactionTime")) }.getOrNull() ?: return null
        if (pence == 0L) return null
        val signed = if (item.text("direction") == "IN") pence else -pence
        val note = item.text("reference")
        val name =
            Hunter.nice(item.text("counterPartyName").ifEmpty { note }.replace(passedOn, "")).ifBlank { "Payment" }
        val guess = Cats.guess(name, signed, Books.choices.learned)
        return Txn(
            key(item),
            time.atZone(ZoneId.systemDefault()).toLocalDate().toString(),
            signed,
            name,
            if (guess == "Other") kinds[item.text("spendingCategory")] ?: "Other" else guess,
            SOURCE,
            NAME,
            if (note.equals(name, ignoreCase = true)) "" else note,
            time.toEpochMilli(),
        )
    }

    /** How an entry read from the bank itself is marked. */
    const val SOURCE = "bank"

    /** Put before a shop's name by the cards and tills the money goes through. */
    private val passedOn = Regex("^(?:CRV|SQ|SumUp|ZETTLE_|PAYPAL|SP|IZ)\\s?\\*+\\s?", RegexOption.IGNORE_CASE)

    private val kinds =
        mapOf(
            "GROCERIES" to "Groceries",
            "EATING_OUT" to "Eating out",
            "COFFEE" to "Eating out",
            "TAKEAWAY" to "Eating out",
            "TRANSPORT" to "Transport",
            "FUEL" to "Transport",
            "CAR" to "Transport",
            "BILLS_AND_SERVICES" to "Bills",
            "BIKE" to "Transport",
            "SHOPPING" to "Shopping",
            "CLOTHES" to "Shopping",
            "ENTERTAINMENT" to "Entertainment",
            "HOME" to "Home",
            "RENT" to "Home",
            "MORTGAGE" to "Home",
            "FAMILY" to "Family",
            "KIDS" to "Family",
            "CASH" to "Cash",
            "SAVING" to "Transfers",
            "INCOME" to "Income",
            "MEDICAL" to "Health",
            "HEALTH_AND_BEAUTY" to "Health",
        )

    private fun ask(token: String, path: String, vararg query: Pair<String, String>): JsonObject {
        val url = (host + path).toHttpUrl().newBuilder()
        for ((name, value) in query) url.addQueryParameter(name, value)
        val request =
            Request.Builder()
                .url(url.build())
                .header("Authorization", "Bearer $token")
                .header("Accept", "application/json")
                .header("User-Agent", "KueMoney")
                .build()
        for (turn in 0..2) {
            // Starling answers five a second at most.
            Thread.sleep(if (turn == 0) 220L else 2500L)
            Net.http.newCall(request).execute().use { r ->
                if (r.isSuccessful) return JsonParser.parseString(r.body.string()).asJsonObject
                if (r.code != 429 || turn == 2) throw Refused(r.code)
            }
        }
        throw Refused(429)
    }

    private fun JsonObject.text(name: String): String = get(name)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun JsonObject.list(name: String): List<JsonObject> =
        (get(name) as? JsonArray)?.filterIsInstance<JsonObject>().orEmpty()

    // Putting it with what is there already

    /**
     * [have] with what the bank says put in it. An entry the bank told of before is brought up to date, and one that a
     * notification or a statement told of becomes the bank's own, with the category the person gave it. [void] came to
     * nothing, and [gone] were taken out by the person.
     */
    fun merge(have: List<Txn>, bank: List<Txn>, void: Set<String>, gone: Set<String>): List<Txn> {
        val out = have.filter { it.id !in void }.toMutableList()
        val at = out.withIndex().associate { it.value.id to it.index }
        val fresh = ArrayList<Txn>()
        for (b in bank) {
            val i = at[b.id]
            if (i != null) out[i] = out[i].copy(day = b.day, pence = b.pence, at = b.at)
            else if (b.id !in gone) fresh += b
        }
        val sums = out.withIndex().filter { it.value.source != SOURCE }.groupBy { it.value.pence }
        val pairs =
            fresh
                .flatMapIndexed { i, b ->
                    sums[b.pence].orEmpty().mapNotNull { (j, h) -> apart(h, b)?.let { Triple(it, i, j) } }
                }
                .sortedBy { it.first }
        val placed = HashSet<Int>()
        val taken = HashSet<Int>()
        for ((_, i, j) in pairs) if (i !in placed && j !in taken) {
            placed += i
            taken += j
            val h = out[j]
            out[j] = fresh[i].copy(category = if (h.category == "Other") fresh[i].category else h.category)
        }
        return out + fresh.filterIndexed { i, _ -> i !in placed }
    }

    /** How far an entry is from the bank's own of the same sum, or null when it can't be the same payment. */
    internal fun apart(h: Txn, b: Txn): Int? {
        val days = daysApart(h.day, b.day)?.toInt() ?: return null
        val account = h.account.lowercase(Locale.UK)
        val named = alike(h.text, b.text)
        val near = days * 2 + if (named) 0 else 1
        return when {
            account.startsWith("starling") -> if (days <= 5) near else null
            h.source == "typed" -> if (named && days <= 3) 20 + near else null
            // A card that pays from this account tells of the same payment, often without the shop's name.
            passes(account) -> if (days <= 1 || (named && days <= 3)) 10 + near else null
            else -> null
        }
    }

    private fun passes(account: String) =
        account.contains("curve") || account.contains("wallet") || account.contains("google pay")
}
