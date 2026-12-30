// v2026.12.30
package art.kquinn.kuemoney

import android.content.Context
import android.content.Intent
import android.graphics.drawable.Drawable
import android.icu.util.TimeZone
import android.telephony.TelephonyManager
import java.util.Locale

/** A country whose banks are listed. [money]: its currency ("GBP"); [sign]: how that is written ("£"). */
data class Area(val code: String, val money: String, val sign: String, val name: String)

val UK = Area("GB", "GBP", "£", "United Kingdom")

/** A bank, card or wallet. [apps]: the names Android knows its apps by; none when it has no app. */
data class Bank(val name: String, val area: String, val kind: String, val apps: List<String>) {
    /** Only a credit card: money that comes in to it is the bill being paid. */
    val isCard: Boolean
        get() = kind == "card"

    /** Pays from other banks' cards, so the same payment can be told of twice. */
    val isWallet: Boolean
        get() = kind == "wallet"
}

object Banks {
    /** The area of banks that are used in every country. */
    const val EVERYWHERE = "*"

    private val list: Pair<List<Area>, List<Bank>> by lazy { read(BANK_LIST) }

    val areas: List<Area>
        get() = list.first

    internal fun read(text: String): Pair<List<Area>, List<Bank>> {
        val areas = ArrayList<Area>()
        val banks = ArrayList<Bank>()
        var code = ""
        for (line in text.lines().map { it.trim() }.filter { it.isNotEmpty() }) {
            val parts = line.split('|')
            if (line.startsWith("@")) {
                code = parts[0].drop(1)
                if (code != EVERYWHERE) areas += Area(code, parts[1], parts[2], parts[3])
            } else {
                val words = parts[1].split(' ').filter { it.isNotEmpty() }
                val kind = words.firstOrNull { '.' !in it } ?: "bank"
                banks += Bank(parts[0], code, kind, words.filter { '.' in it })
            }
        }
        return areas to banks
    }

    fun area(code: String): Area? = areas.firstOrNull { it.code == code.uppercase(Locale.ROOT) }

    /** An area's banks and those used everywhere, by name. */
    fun of(area: Area): List<Bank> =
        list.second.filter { it.area == area.code || it.area == EVERYWHERE }.sortedBy { it.name.lowercase(Locale.UK) }

    /** The bank an app belongs to, whatever country it is of; one of [area]'s first. */
    fun forApp(app: String, area: Area? = null): Bank? {
        val all = list.second.filter { app in it.apps }
        return all.firstOrNull { it.area == area?.code } ?: all.firstOrNull()
    }

    /** The bank named first in some words ("Barclays Visa ••1234"); of two names that start together, the longer. */
    fun named(words: String, area: Area): Bank? {
        val low = words.lowercase(Locale.UK)
        return of(area)
            .filter { !it.isWallet }
            .sortedByDescending { it.name.length }
            .mapNotNull { b ->
                val name = b.name.lowercase(Locale.UK).removeSuffix(" bank")
                val found = Regex("(?<![\\p{L}\\d])" + Regex.escape(name) + "(?![\\p{L}\\d])").find(low)
                found?.let { b to it.range.first }
            }
            .minByOrNull { it.second }
            ?.first
    }

    /**
     * The bank a statement is from, by the words at the top of its first page and at its foot: between them are the
     * names of shops, some of which are banks too.
     */
    fun whose(page: List<Word>, area: Area): Bank? {
        val end = page.maxOfOrNull { it.bottom } ?: return null
        fun words(part: List<Word>) = part.sortedBy { it.top }.joinToString(" ") { it.text }
        return named(words(page.filter { it.bottom < 0.3f * end }), area)
            ?: named(words(page.filter { it.top > 0.9f * end }), area)
    }

    // On this phone

    /**
     * The area the phone is in: the one its SIM is from, else the network's, else its clock's (a tablet has neither of
     * the others), else its language's.
     */
    fun here(context: Context): Area {
        val phone = context.getSystemService(TelephonyManager::class.java)
        val codes =
            listOf(
                runCatching { phone?.simCountryIso }.getOrNull(),
                runCatching { phone?.networkCountryIso }.getOrNull(),
                runCatching { TimeZone.getRegion(TimeZone.getDefault().id) }.getOrNull(),
                Locale.getDefault().country,
            )
        return codes.filterNot { it.isNullOrEmpty() }.firstNotNullOfOrNull { area(it!!) } ?: areas.first()
    }

    fun onPhone(context: Context, app: String): Boolean = runCatching {
        context.packageManager.getApplicationInfo(app, 0).enabled
    }
        .getOrDefault(false)

    /** The banks whose app is on this phone, from every area: somebody can bank in more than one country. */
    fun onPhone(context: Context, area: Area): List<Bank> {
        val apps = list.second.flatMap { it.apps }.distinct().filter { onPhone(context, it) }
        return apps.mapNotNull { forApp(it, area) }.distinct().sortedBy { it.name.lowercase(Locale.UK) }
    }

    /** The app of [bank] that is on this phone. */
    fun app(context: Context, bank: Bank): String? = bank.apps.firstOrNull { onPhone(context, it) }

    fun icon(context: Context, app: String): Drawable? = runCatching {
        context.packageManager.getApplicationIcon(app)
    }
        .getOrNull()

    fun open(context: Context, app: String): Boolean = runCatching {
        val start = context.packageManager.getLaunchIntentForPackage(app) ?: return false
        context.startActivity(start.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
        .isSuccess

    /** Every app with an icon on the home screen, for a bank that isn't listed: what Android calls it, and its name. */
    fun apps(context: Context): List<Pair<String, String>> {
        val pm = context.packageManager
        val start = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return runCatching { pm.queryIntentActivities(start, 0) }
            .getOrDefault(emptyList())
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .filter { it.first != context.packageName }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase(Locale.UK) }
    }
}
