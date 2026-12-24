// v2026.12.24
package art.kquinn.kuevault

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.io.File
import java.util.TimeZone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

/**
 * Where a year of mail stands. [gmail]: how many emails Gmail has for it (and [gmailBytes]); [safe]: every one is on
 * this phone at the right size; [copied]: the year's mbox file is on the backup place at the right size; [binned]: how
 * many were moved to Gmail's bin (Gmail deletes them for good after 30 days).
 */
data class MailYear(
    val year: Int,
    val gmail: Int,
    val gmailBytes: Long,
    val onPhone: Int = 0,
    val safe: Boolean = false,
    val copied: Boolean = false,
    val copiedTo: String = "",
    val binned: Int = 0,
)

/** One email in the search. */
data class MailHit(
    val id: Long,
    val year: Int,
    val uid: Long,
    val path: String,
    val date: Long,
    val from: String,
    val to: String,
    val subject: String,
    val snippet: String,
    val attachments: Int,
)

/** The search over every archived email, kept on the phone. */
class MailIndex(context: Context) : SQLiteOpenHelper(context.applicationContext, "mail.db", null, 1) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE mail (id INTEGER PRIMARY KEY, account TEXT, year INTEGER, uid INTEGER, path TEXT, date INTEGER, sender TEXT, receiver TEXT, subject TEXT, snippet TEXT, attachments INTEGER, UNIQUE(account, uid))"
        )
        db.execSQL("CREATE INDEX mail_date ON mail(account, date)")
        db.execSQL("CREATE VIRTUAL TABLE mail_words USING fts4(sender, receiver, subject, body, files)")
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

    fun has(account: String, uid: Long): Boolean =
        readableDatabase
            .rawQuery("SELECT 1 FROM mail WHERE account=? AND uid=?", arrayOf(account, uid.toString()))
            .use { it.moveToFirst() }

    fun add(account: String, year: Int, uid: Long, file: File, info: MailInfo) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val v =
                ContentValues().apply {
                    put("account", account)
                    put("year", year)
                    put("uid", uid)
                    put("path", file.absolutePath)
                    put("date", info.date)
                    put("sender", info.from)
                    put("receiver", info.to)
                    put("subject", info.subject)
                    put("snippet", info.text.take(200))
                    put("attachments", info.attachments.size)
                }
            val id = db.insertWithOnConflict("mail", null, v, SQLiteDatabase.CONFLICT_REPLACE)
            db.delete("mail_words", "docid=?", arrayOf(id.toString()))
            db.insert(
                "mail_words",
                null,
                ContentValues().apply {
                    put("docid", id)
                    put("sender", info.from)
                    put("receiver", info.to)
                    put("subject", info.subject)
                    put("body", info.text)
                    put("files", info.attachments.joinToString(" "))
                },
            )
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun count(account: String): Int =
        readableDatabase.rawQuery("SELECT COUNT(*) FROM mail WHERE account=?", arrayOf(account)).use {
            if (it.moveToFirst()) it.getInt(0) else 0
        }

    /**
     * Newest first. Words are matched anywhere in sender, to, subject, body and attachment names, each as the start of
     * a word ("inv" finds "invoice"); "from:" and "year:" narrow it. Empty words: the newest emails.
     */
    fun search(account: String, words: String, limit: Int = 300): List<MailHit> {
        val parsed = MailSearch.parse(words)
        val args = ArrayList<String>()
        val where = StringBuilder("m.account=?")
        args += account
        if (parsed.year != null) {
            where.append(" AND m.year=?")
            args += parsed.year.toString()
        }
        if (parsed.attachments) where.append(" AND m.attachments>0")
        val match = MailSearch.match(parsed)
        val sql =
            if (match.isEmpty()) "SELECT m.* FROM mail m WHERE $where ORDER BY m.date DESC LIMIT $limit"
            else {
                args += match
                "SELECT m.* FROM mail m JOIN mail_words w ON w.docid=m.id WHERE $where AND mail_words MATCH ? ORDER BY m.date DESC LIMIT $limit"
            }
        return readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            val out = ArrayList<MailHit>()
            while (c.moveToNext()) out +=
                MailHit(
                    c.getLong(c.getColumnIndexOrThrow("id")),
                    c.getInt(c.getColumnIndexOrThrow("year")),
                    c.getLong(c.getColumnIndexOrThrow("uid")),
                    c.getString(c.getColumnIndexOrThrow("path")),
                    c.getLong(c.getColumnIndexOrThrow("date")),
                    c.getString(c.getColumnIndexOrThrow("sender")).orEmpty(),
                    c.getString(c.getColumnIndexOrThrow("receiver")).orEmpty(),
                    c.getString(c.getColumnIndexOrThrow("subject")).orEmpty(),
                    c.getString(c.getColumnIndexOrThrow("snippet")).orEmpty(),
                    c.getInt(c.getColumnIndexOrThrow("attachments")),
                )
            out
        }
    }
}

/** Turning what a person types into a search. Plain Kotlin so the tests can check it. */
object MailSearch {
    data class Parsed(val words: List<String>, val from: List<String>, val year: Int?, val attachments: Boolean)

    fun parse(text: String): Parsed {
        val words = ArrayList<String>()
        val from = ArrayList<String>()
        var year: Int? = null
        var attach = false
        for (raw in text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }) {
            val t = raw.lowercase()
            when {
                t.startsWith("from:") && t.length > 5 -> from += t.substring(5)
                t.startsWith("year:") -> year = t.substring(5).toIntOrNull()
                t == "has:attachment" || t == "attachment" || t == "attachments" -> attach = true
                Regex("(19|20)\\d\\d").matches(t) && year == null -> year = t.toInt()
                else -> words += t
            }
        }
        return Parsed(words, from, year, attach)
    }

    /** The full-text match: every word as a word start; letters and digits only, so nothing typed can break it. */
    fun match(p: Parsed): String {
        fun clean(w: String) =
            w.replace(Regex("[^\\p{L}\\p{N}@._-]"), " ").trim().split(Regex("[\\s@._-]+")).filter { it.isNotEmpty() }
        val parts = ArrayList<String>()
        for (w in p.words) clean(w).forEach { parts += "$it*" }
        for (f in p.from) clean(f).forEach { parts += "sender:$it*" }
        return parts.joinToString(" ")
    }
}

/** The Gmail account, what each year holds, and the work of bringing it out. */
object Mail {
    var account by mutableStateOf("")
        private set

    val years = mutableStateListOf<MailYear>()
    /** What is happening now, for the screen. Empty when nothing is. */
    var doing by mutableStateOf("")
    var fraction by mutableFloatStateOf(0f)
    var running by mutableStateOf(false)
    /** Whole-app switch, on to start: each finished year is copied to the backup place by itself. */
    var copyByItself by mutableStateOf(true)
        private set

    private val gson = Gson()
    private lateinit var app: Context
    val zone: TimeZone
        get() = TimeZone.getTimeZone("Europe/London")

    fun ready(): Boolean = ::app.isInitialized

    private var shared: MailIndex? = null

    /** The one search, shared by the screen and the work. */
    @Synchronized fun index(context: Context): MailIndex = shared ?: MailIndex(context).also { shared = it }

    fun init(context: Context) {
        app = context.applicationContext
        val p = prefs()
        account = p.getString("account", "").orEmpty()
        copyByItself = p.getBoolean("copyByItself", true)
        years.clear()
        runCatching {
            val list: List<MailYear>? =
                gson.fromJson(p.getString("years", null), object : TypeToken<List<MailYear>>() {}.type)
            list?.let { years.addAll(it.sortedBy { y -> y.year }) }
        }
    }

    private fun prefs() = app.getSharedPreferences("mail", Context.MODE_PRIVATE)

    private fun saveYears() = prefs().edit().putString("years", gson.toJson(years.toList())).apply()

    fun chooseCopyByItself(on: Boolean) {
        copyByItself = on
        prefs().edit().putBoolean("copyByItself", on).apply()
    }

    fun archive(): MailArchive? {
        if (account.isEmpty()) return null
        val password = Secrets.read(app, "mail:" + account) ?: return null
        return MailArchive(account, password)
    }

    /** Where this phone keeps the account's mail: one folder per year, one file per email. */
    fun root(context: Context, acct: String = account): File =
        File(
            context.getExternalFilesDir(null) ?: context.filesDir,
            "mail/" + acct.lowercase().replace(Regex("[^a-z0-9@._-]"), "_"),
        )

    fun yearDir(context: Context, year: Int) = File(root(context), year.toString())

    /** Signs in with the address and app password; kept (locked) only if Gmail lets KueVault in. */
    suspend fun connect(context: Context, address: String, appPassword: String): String =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val a = address.trim().lowercase()
            val pw = appPassword.replace(" ", "").trim()
            if (!a.contains('@')) return@withContext "Type the Gmail address."
            if (pw.length < 16) return@withContext "The app password is 16 letters."
            try {
                MailArchive(a, pw).check()
                Secrets.keep(context, "mail:$a", pw)
                prefs().edit().putString("account", a).apply()
                kotlinx.coroutines.withContext(Dispatchers.Main) { account = a }
                Report.note("mail: connected $a")
                "Connected to $a."
            } catch (e: MailArchive.WrongPassword) {
                Report.note("mail: sign-in refused for $a")
                "Gmail turned that down. Check the address, and make a new app password if need be."
            } catch (e: Exception) {
                Report.note("mail: couldn't reach Gmail: " + e.javaClass.simpleName + " " + e.message)
                "Gmail couldn't be reached. Is the phone online?"
            }
        }

    fun disconnect(context: Context) {
        Secrets.forget(context, "mail:$account")
        prefs().edit().remove("account").apply()
        account = ""
    }

    private suspend fun main(work: () -> Unit) = kotlinx.coroutines.withContext(Dispatchers.Main) { work() }

    /** Reads what Gmail holds, year by year. Keeps what is already known about each year. */
    suspend fun readGmail(a: MailArchive) {
        main {
            doing = "Reading what's in Gmail"
            fraction = 0f
        }
        val all =
            a.everything({ done, total ->
                runBlocking {
                    main {
                        doing = "Reading what's in Gmail · $done of $total"
                        fraction = if (total > 0) done.toFloat() / total else 0f
                    }
                }
            })
        val counted = MailArchive.years(all, zone)
        main {
            val next = counted.map { c ->
                val known = years.firstOrNull { it.year == c.year }
                (known ?: MailYear(c.year, c.count, c.bytes)).copy(
                    gmail = c.count,
                    gmailBytes = c.bytes,
                    safe = known?.safe == true && known.gmail == c.count && known.onPhone >= c.count,
                )
            }
            // A year Gmail no longer has (all moved to the bin) is kept, so what is archived still shows.
            val gone =
                years.filter { y -> counted.none { it.year == y.year } }.map { it.copy(gmail = 0, gmailBytes = 0) }
            years.clear()
            years.addAll((next + gone).sortedBy { it.year })
            saveYears()
        }
        Report.note(
            "mail: Gmail has ${all.size} emails, " + counted.joinToString { it.year.toString() + "=" + it.count }
        )
    }

    /** Brings one year onto the phone and into the search, then checks it. Gives back true when the year is safe. */
    suspend fun bringYear(context: Context, a: MailArchive, year: Int, index: MailIndex, stop: () -> Boolean): Boolean {
        val dir = yearDir(context, year)
        main {
            doing = "$year: bringing mail in"
            fraction = 0f
        }
        val remotes =
            a.bringYear(
                year,
                dir,
                zone,
                progress = { done, total, bytes ->
                    runBlocking {
                        main {
                            doing = "$year: $done of $total emails · " + Vault.size(bytes)
                            fraction = if (total > 0) done.toFloat() / total else 1f
                        }
                    }
                },
                onSaved = { file, r ->
                    runCatching { index.add(account, year, r.uid, file, MailRead.info(file)) }
                        .onFailure { Report.note("mail: couldn't read ${file.name} for the search: " + it.message) }
                },
                stop = stop,
            )
        // Any already on the phone but missing from the search (an earlier run stopped part way) are added now.
        for (r in remotes) if (!index.has(account, r.uid)) {
            val f = File(dir, r.uid.toString() + ".eml")
            if (f.exists()) runCatching { index.add(account, year, r.uid, f, MailRead.info(f)) }
        }
        val (ok, missing) = MailArchive.check(dir, remotes)
        val safe = missing.isEmpty() && !stop()
        main {
            update(year) {
                it.copy(
                    gmail = remotes.size,
                    gmailBytes = remotes.sumOf { r -> r.size },
                    onPhone = ok.size,
                    safe = safe,
                )
            }
        }
        Report.note(
            "mail: $year on the phone ${ok.size} of ${remotes.size}" +
                if (missing.isNotEmpty()) " (missing ${missing.size})" else " - safe"
        )
        return safe
    }

    /**
     * Copies a safe year to Mail's place as one mbox file, and checks the copy's size. The place is one Google account
     * or a home computer, as with every KueVault section: never split across several.
     */
    suspend fun copyYear(context: Context, year: Int): Boolean {
        val place = Vault.homeOf(Section.MAIL) ?: return false
        val store = Work.store(context, place) ?: return false
        val dir = yearDir(context, year)
        val mbox = File(context.cacheDir, "mail-$year.mbox")
        val name = "Mail " + account + " " + year + ".mbox"
        return try {
            main {
                doing = "$year: making the year's mail file"
                fraction = 0f
            }
            val n = MailArchive.toMbox(dir, mbox)
            main {
                doing = "$year: copying to " + place.label
                fraction = 0f
            }
            val show = { p: Int ->
                runBlocking {
                    main {
                        fraction = p / 100f
                        doing = "$year: copying to " + place.label + " · $p%"
                    }
                }
            }
            val there: Long =
                when (store) {
                    is HomeStore -> store.putFile("Mail\\" + account + "\\" + name, mbox, show)
                    else -> {
                        // A copy left by an earlier try that stopped part way goes to the bin first, so there's only
                        // one.
                        runCatching { store.list(Section.MAIL).filter { it.name == name }.forEach { store.bin(it) } }
                        store
                            .upload(
                                context,
                                Section.MAIL,
                                Uri.fromFile(mbox),
                                name,
                                "application/mbox",
                                mbox.length(),
                                show,
                            )
                            .size
                    }
                }
            val ok = there == mbox.length()
            main { update(year) { it.copy(copied = ok, copiedTo = place.id) } }
            Report.note(
                "mail: $year copied to " +
                    Vault.describe(place) +
                    " ($n emails, " +
                    mbox.length() +
                    " bytes, there " +
                    there +
                    ")" +
                    if (ok) "" else " - SIZE DIFFERS"
            )
            ok
        } catch (e: Exception) {
            Report.note("mail: $year copy failed: " + e.javaClass.simpleName + " " + e.message)
            main {
                Work.problem = place.label + " couldn't be reached to copy $year. It will be tried again next time."
            }
            false
        } finally {
            mbox.delete()
        }
    }

    /**
     * Moves a year's emails to Gmail's bin, only those on the phone at exactly the right size, and only when the year
     * is also copied to the backup place. Gmail deletes them for good 30 days later.
     */
    suspend fun freeYear(context: Context, year: Int): String =
        kotlinx.coroutines.withContext(Dispatchers.IO) {
            val y = years.firstOrNull { it.year == year } ?: return@withContext "Nothing known about $year yet."
            if (!y.safe || !y.copied) return@withContext "$year isn't in two places yet, so it stays in Gmail."
            val a = archive() ?: return@withContext "Connect Gmail first."
            main {
                running = true
                doing = "$year: checking against Gmail"
                fraction = 0f
            }
            try {
                // Checked again against Gmail now, just before anything leaves it.
                val dir = yearDir(context, year)
                val remotes = a.bringYear(year, dir, zone, progress = { _, _, _ -> }, onSaved = { _, _ -> })
                val (ok, missing) = MailArchive.check(dir, remotes)
                if (missing.isNotEmpty())
                    return@withContext "${missing.size} emails from $year aren't on the phone yet. Nothing was moved."
                main { doing = "$year: moving ${ok.size} emails to Gmail's bin" }
                val moved = a.toBin(ok)
                main {
                    update(year) { it.copy(binned = it.binned + moved, gmail = (it.gmail - moved).coerceAtLeast(0)) }
                }
                Report.note("mail: $year moved $moved to Gmail's bin")
                "$moved emails from $year moved to Gmail's bin. Gmail deletes them for good in 30 days."
            } catch (e: Exception) {
                Report.note("mail: freeing $year failed: " + e.javaClass.simpleName + " " + e.message)
                "Gmail couldn't be reached. Nothing was moved."
            } finally {
                main {
                    running = false
                    doing = ""
                    fraction = 0f
                }
            }
        }

    private fun update(year: Int, how: (MailYear) -> MailYear) {
        val i = years.indexOfFirst { it.year == year }
        if (i >= 0) years[i] = how(years[i])
        saveYears()
    }

    /** "2,431 emails · 1.2 GB". */
    fun line(count: Int, bytes: Long): String =
        "%,d".format(count) + (if (count == 1) " email" else " emails") + " · " + Vault.size(bytes)
}
