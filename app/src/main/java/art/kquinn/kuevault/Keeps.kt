// v2026.12.31
package art.kquinn.kuevault

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.google.gson.Gson
import java.io.File
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

/** A box, a cupboard or a suitcase, and what is in it. */
data class Box(val id: String = UUID.randomUUID().toString().take(8), val name: String = "", val where: String = "", val what: String = "") {
    /** What is in it on one line. */
    val listed: String
        get() = what.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
}

/** A paper that runs out: a passport, a licence, a membership. [day] is days since 1 Jan 1970. */
data class Renewal(val id: String = UUID.randomUUID().toString(), val name: String = "", val day: Long = 0, val notes: String = "")

/** Boxes, what runs out, and what someone trusted would need to know. Kept on the phone and in Android's own backup. */
object Keeps {
    private class Kept(val boxes: List<Box>?, val renewals: List<Renewal>?, val word: String?)

    var boxes by mutableStateOf<List<Box>>(emptyList())
        private set

    var renewals by mutableStateOf<List<Renewal>>(emptyList())
        private set

    /** In the person's own words, at the top of the list for someone they trust. */
    var word by mutableStateOf("")
        private set

    private var file: File? = null

    fun init(context: Context) {
        file = File(context.filesDir, "keeps.json")
        val k = runCatching { Gson().fromJson(file!!.readText(), Kept::class.java) }.getOrNull()
        boxes = k?.boxes.orEmpty()
        renewals = k?.renewals.orEmpty()
        word = k?.word.orEmpty()
    }

    private fun save() {
        runCatching { file?.writeText(Gson().toJson(Kept(boxes, renewals, word))) }.onFailure { Report.note("keeps: " + it.message) }
    }

    fun put(b: Box) {
        boxes = if (boxes.any { it.id == b.id }) boxes.map { if (it.id == b.id) b else it } else boxes + b
        save()
    }

    fun drop(b: Box) {
        boxes = boxes.filter { it.id != b.id }
        save()
    }

    fun put(r: Renewal) {
        renewals = (renewals.filter { it.id != r.id } + r).sortedBy { it.day }
        save()
    }

    fun drop(r: Renewal) {
        renewals = renewals.filter { it.id != r.id }
        save()
    }

    fun say(w: String) {
        word = w
        save()
    }

    fun forgetAll() {
        boxes = emptyList()
        renewals = emptyList()
        word = ""
        runCatching { file?.delete() }
    }

    // The sums and words, plain Kotlin

    private val nice = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.UK)

    fun date(day: Long): String = LocalDate.ofEpochDay(day).format(nice)

    /** The boxes with every word of [query] in their name, place or what is in them. */
    fun find(list: List<Box>, query: String): List<Box> {
        val words = Library.plain(query).split(' ').filter { it.isNotEmpty() }
        return if (words.isEmpty()) list else list.filter { b -> Library.plain(b.name + " " + b.where + " " + b.what).let { t -> words.all { it in t } } }
    }

    /** What runs out in about three months, one, or a week, and hasn't been said: a passport can take ten weeks. */
    fun due(list: List<Renewal>, said: Set<String>, today: LocalDate): List<Pair<Renewal, Int>> =
        list.mapNotNull { r ->
            val left = (r.day - today.toEpochDay()).toInt()
            val m = mark(left) ?: return@mapNotNull null
            if (r.id + ":" + m + ":" + r.day in said) null else r to left
        }

    /** Something lent a month ago or more, once for each month, that nobody has been reminded of yet: with how many months. */
    fun out(list: List<Thing>, said: Set<String>, today: LocalDate): List<Pair<Thing, Int>> =
        list.mapNotNull { t ->
            val since = t.lentDay ?: return@mapNotNull null
            if (t.lent.isBlank()) return@mapNotNull null
            val m = ChronoUnit.MONTHS.between(LocalDate.ofEpochDay(since), today).toInt()
            if (m < 1 || lentMark(t, m) in said) null else t to m
        }

    fun lentMark(t: Thing, months: Int) = t.id + ":lent:" + t.lentDay + ":" + months

    fun mark(left: Int): Int? = when (left) { in 0..7 -> 7; in 8..30 -> 30; in 31..90 -> 90; else -> null }

    fun inWords(left: Int): String = when { left < 0 -> "ran out"; left == 0 -> "today"; left == 1 -> "tomorrow"; left < 60 -> "in $left days"; left < 730 -> "in " + left / 30 + " months"; else -> "in " + left / 365 + " years" }

    /**
     * The day a paper runs out, from the words read off it. A passport or identity card has it in the two or three rows
     * of letters and arrows at the foot, with a number to check it by; anything else, it is the last day still to come.
     */
    fun runsOut(words: String, today: LocalDate): LocalDate? {
        val rows = words.uppercase().replace(" ", "")
        for (m in Regex("([0-9]{6})([0-9])[MFX<]([0-9]{6})([0-9])").findAll(rows)) {
            val (born, a, ends, b) = m.destructured
            if (check(born) != a.toInt() || check(ends) != b.toInt()) continue
            runCatching { LocalDate.of(2000 + ends.take(2).toInt(), ends.substring(2, 4).toInt(), ends.takeLast(2).toInt()) }.getOrNull()?.let { return it }
        }
        return words.lines().flatMap { Reader.datesIn(it) }.filter { it.isAfter(today) && it.isBefore(today.plusYears(60)) }.maxOrNull()
    }

    private fun check(digits: String): Int = digits.mapIndexed { i, c -> (c - '0') * intArrayOf(7, 3, 1)[i % 3] }.sum() % 10

    /** A price as typed ("£1,045.50", "449") in pence, or null. */
    fun pence(price: String): Long? = Regex("\\d[\\d,]*(?:\\.\\d{1,2})?").find(price)?.value?.replace(",", "")?.toBigDecimalOrNull()?.movePointRight(2)?.toLong()

    /** What everything with a price on it cost, in the money most of them are in. */
    fun total(list: List<Thing>): String {
        val sum = list.mapNotNull { pence(it.price) }.sum()
        val sign = list.mapNotNull { t -> t.price.firstOrNull { it in "£€$" } }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: '£'
        return sign + "%,.2f".format(Locale.UK, sum / 100.0)
    }

    /** Every thing owned, for an insurer: what it is, its numbers, when and where it was bought and what for. A blank line parts them. */
    fun owned(list: List<Thing>): List<String> =
        list.sortedByDescending { pence(it.price) ?: 0 }.flatMap { t ->
            listOf(
                "*" + t.title + (if (t.price.isBlank()) "" else "  " + t.price),
                listOf(listOf(t.make, t.model).filter { it.isNotBlank() }.joinToString(" "), if (t.serial.isBlank()) "" else "Serial " + t.serial, t.boughtDay?.let { "Bought " + date(it) + (if (t.shop.isBlank()) "" else " at " + t.shop) } ?: t.shop, if (t.kept.isBlank()) "" else "Kept in " + t.kept, if (t.papersOf(Paper.RECEIPT).isEmpty()) "" else "Receipt kept", if (t.papersOf(Paper.PHOTO).isEmpty()) "" else "Photo kept").filter { it.isNotBlank() }.joinToString(". "),
                "",
            )
        }

    /** Where everything is, for someone trusted: never a password, and it says so. */
    fun trusted(word: String, places: List<Pair<String, List<String>>>, sealed: Int, things: List<Thing>, boxes: List<Box>, renewals: List<Renewal>): List<String> = buildList {
        if (word.isNotBlank()) {
            addAll(word.trim().lines())
            add("")
        }
        add("*Where the files are")
        if (places.isEmpty()) add("No storage is connected yet.")
        for ((p, s) in places) add(p + (if (s.isEmpty()) "" else ": " + s.joinToString(", ")))
        add("In each, look in the folder called KueVault. Passwords are not written here on purpose.")
        if (sealed > 0) add((if (sealed == 1) "1 file is" else "$sealed files are") + " sealed, and open only in KueVault with the seal's password or its two halves.")
        add("")
        if (renewals.isNotEmpty()) {
            add("*What runs out")
            for (r in renewals) add(r.name + ", " + date(r.day) + (if (r.notes.isBlank()) "" else ". " + r.notes))
            add("")
        }
        if (boxes.isNotEmpty()) {
            add("*Boxes")
            for (b in boxes) add(b.name + (if (b.where.isBlank()) "" else ", " + b.where) + (if (b.what.isBlank()) "" else ": " + b.listed))
            add("")
        }
        val lent = things.filter { it.lent.isNotBlank() }
        if (lent.isNotEmpty()) {
            add("*Lent out")
            for (t in lent) add(t.title + ", to " + t.lent)
            add("")
        }
        if (things.isNotEmpty()) {
            add("*Things owned: " + things.size + ", which cost " + total(things))
            for (t in things.sortedByDescending { pence(it.price) ?: 0 }) add(t.title + (if (t.price.isBlank()) "" else ", " + t.price))
        }
    }

    // On paper

    private const val WIDE = 595
    private const val TALL = 842

    /** [lines] on A4, as many pages as it takes. A line that begins with a star is set in bold. */
    fun pdf(title: String, under: String, lines: List<String>, to: File) = onPages(to) { page -> draw(title, under, lines, page) }

    /** One half of the seal's key on a page of its own, with a code to scan and what it is for. */
    fun half(which: Int, words: String, to: File) = onPages(to) { page -> drawHalf(page(1), which, words) }

    private fun onPages(to: File, draw: ((Int) -> Canvas) -> Unit) {
        val doc = PdfDocument()
        var page: PdfDocument.Page? = null
        draw { n ->
            page?.let { doc.finishPage(it) }
            doc.startPage(PdfDocument.PageInfo.Builder(WIDE, TALL, n).create()).also { page = it }.canvas
        }
        page?.let { doc.finishPage(it) }
        to.outputStream().use { doc.writeTo(it) }
        doc.close()
    }

    /** The drawing of it, on whatever [page] gives for each page number. */
    fun draw(title: String, under: String, lines: List<String>, page: (Int) -> Canvas) {
        val edge = 48f
        val plain = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 11f; color = Color.BLACK }
        val bold = Paint(plain).apply { typeface = Typeface.DEFAULT_BOLD; textSize = 12f }
        val big = Paint(plain).apply { typeface = Typeface.DEFAULT_BOLD; textSize = 22f }
        val small = Paint(plain).apply { textSize = 9f; color = Color.DKGRAY }
        var n = 1
        var c = page(n)
        var y = edge + 12
        fun number() = c.drawText(n.toString(), WIDE - edge - 10, TALL - 28f, small)
        fun turn() {
            number()
            c = page(++n)
            y = edge + 12
        }
        c.drawText(title, edge, y + 8, big)
        y += 28
        c.drawText(under, edge, y, small)
        y += 26
        for (l in lines) {
            val p = if (l.startsWith("*")) bold else plain
            if (l.isBlank()) {
                y += 8
                continue
            }
            // A heading never stands alone at the foot of a page.
            if (l.startsWith("*") && y > TALL - 110) turn()
            for (row in wrap(l.removePrefix("*"), p, WIDE - edge * 2)) {
                if (y > TALL - 54) turn()
                c.drawText(row, edge, y, p)
                y += p.textSize * 1.45f
            }
        }
        number()
    }

    fun drawHalf(c: Canvas, which: Int, words: String) {
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 12f }
        val big = Paint(ink).apply { textSize = 22f; typeface = Typeface.DEFAULT_BOLD }
        val code = Paint(ink).apply { textSize = 17f; typeface = Typeface.MONOSPACE }
        var y = 70f
        c.drawText("Half " + which + " of 2: the key to my sealed files", 48f, y, big)
        y += 36
        val say = "Please keep this somewhere safe. On its own it opens nothing. Someone else has the other half. With both, and KueVault on a phone, the sealed files can be opened: connect the place they are in, open Sealed, and choose \"Open with two halves\"."
        for (l in wrap(say, ink, WIDE - 96f)) {
            c.drawText(l, 48f, y, ink)
            y += 18
        }
        y += 14
        Qr.of(words)?.let { qr ->
            val one = 220f / qr.size
            for (j in 0 until qr.size) for (i in 0 until qr.size) if (qr[i, j]) c.drawRect(48 + i * one, y + j * one, 48 + (i + 1) * one + 0.1f, y + (j + 1) * one + 0.1f, ink)
        }
        y += 256
        for (r in words.split(' ').chunked(7)) {
            c.drawText(r.joinToString(" "), 48f, y, code)
            y += 26
        }
    }

    private fun wrap(text: String, p: Paint, wide: Float): List<String> {
        val out = ArrayList<String>()
        var row = ""
        for (word in text.split(' ')) {
            val next = if (row.isEmpty()) word else "$row $word"
            if (p.measureText(next) <= wide || row.isEmpty()) row = next
            else {
                out += row
                row = word
            }
        }
        return out + row
    }

    /** A label to stick on a box: a code that opens it in KueVault, and its name and what is in it in words. */
    fun label(b: Box): Bitmap {
        val qr = Qr.of("kuevault://box/" + b.id)
        val out = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK }
        if (qr != null) {
            val one = 500f / qr.size
            for (y in 0 until qr.size) for (x in 0 until qr.size) if (qr[x, y]) c.drawRect(50 + x * one, 50 + y * one, 50 + (x + 1) * one + 0.5f, 50 + (y + 1) * one + 0.5f, ink)
        }
        val big = Paint(ink).apply { textSize = 76f; typeface = Typeface.DEFAULT_BOLD }
        val mid = Paint(ink).apply { textSize = 36f }
        var y = 130f
        for (r in wrap(b.name, big, 560f).take(2)) {
            c.drawText(r, 600f, y, big)
            y += 86
        }
        if (b.where.isNotBlank()) {
            c.drawText(b.where, 600f, y, mid)
            y += 56
        }
        y += 6
        for (r in wrap(b.listed, mid, 560f)) {
            if (y > 560) break
            c.drawText(r, 600f, y, mid)
            y += 46
        }
        return out
    }
}
