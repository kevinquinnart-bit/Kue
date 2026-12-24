// v2026.12.24
package art.kquinn.kuehealth

// Reads the files people get back when they ask for their own health data: Samsung (the zips from
// privacy.samsung.com, or Samsung Health's own download), Fitbit (Google Takeout), Apple Health, Garmin, and plain
// tables (Withings and others). Everything is read on the phone.

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import java.io.BufferedInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import net.lingala.zip4j.ZipFile
import net.lingala.zip4j.model.FileHeader

/** A zip that needs a password. [wrong]: one was tried and didn't open it. */
class Locked(val wrong: Boolean) : Exception()

object Bring {
    const val SAMSUNG = "Samsung Health"
    const val FITBIT = "Fitbit"
    const val APPLE = "Apple Health"
    const val GARMIN = "Garmin"
    const val WITHINGS = "Withings"
    const val OTHER = "Other files"

    private fun base(path: String) = path.replace('\\', '/').substringAfterLast('/')

    private fun norm(t: String) = t.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    /** Samsung's name for the kind of readings in a file, or null when it isn't one KueHealth uses. */
    fun samsung(path: String): String? {
        val name = base(path)
        if (!name.endsWith(".csv", true)) return null
        val bare = name.dropLast(4)
        // From the phone: "com.samsung.shealth.tracker.heart_rate.20211103.csv". From the website: "Heart Rate/Heart
        // Rate.csv".
        val phone = bare.startsWith("com.samsung.", true)
        val k =
            if (phone)
                norm(
                    bare
                        .replace(Regex("\\.\\d+$"), "")
                        .replace(Regex("^com\\.samsung\\.s?health\\.(tracker\\.)?", RegexOption.IGNORE_CASE), "")
                )
            else norm(bare)
        val kind =
            when (k) {
                "stepdailytrend",
                "dailystepcounttrend",
                "dailysteptrend" -> "trend"
                "pedometerdaysummary" -> "pedometer"
                "activitydaysummary" -> "activity"
                "sleep" -> "sleep"
                "sleepstage",
                "sleepstages" -> "stage"
                "heartrate" -> "heart"
                "weight" -> "weight"
                "bloodpressure" -> "pressure"
                "oxygensaturation",
                "oxygensaturationspo2" -> "oxygen"
                "bloodglucose" -> "sugar"
                "waterintake" -> "water"
                "exercise" -> "exercise"
                "caloriesburned",
                "caloriesburneddetails" -> "calories"
                else -> null
            }
        val folder = norm(path.replace('\\', '/').substringBeforeLast('/', "").substringAfterLast('/'))
        return kind?.takeIf { phone || folder == k || it in listOf("trend", "pedometer", "activity") }
    }

    private val fitbitName =
        Regex("^(steps|sleep|weight|resting_heart_rate|heart_rate|exercise)-\\d.*\\.json$", RegexOption.IGNORE_CASE)

    private val healthy =
        listOf(
            "step",
            "sleep",
            "heart",
            "weight",
            "pressure",
            "oxygen",
            "spo2",
            "glucose",
            "sugar",
            "pedometer",
            "activit",
            "exercise",
            "calorie",
            "water",
            "pulse",
        )
    /** Tables that look like readings but aren't: a goal of 6,000 steps isn't 6,000 steps. */
    private val notReadings =
        listOf(
            "goal",
            "target",
            "best",
            "record",
            "reward",
            "badge",
            "insight",
            "report",
            "recommend",
            "favorite",
            "favourite",
            "frequent",
            "preference",
            "profile",
            "weather",
            "histogram",
            "milestone",
            "subscription",
            "tip",
        )

    fun fine(path: String) = Regex("(^|/)(jsons|files)/").containsMatchIn(path)

    val FINE = Left("jsons folder", "Fine detail, already in the tables")

    /**
     * Whether the name says a file probably holds readings. Only used to decide if a locked zip is worth asking about.
     */
    fun likely(path: String): Boolean {
        val n = norm(base(path).substringBeforeLast('.'))
        return samsung(path) != null ||
            fitbitName.matches(base(path)) ||
            garmin(base(path)) != null ||
            (kindOf(base(path)) != "" && healthy.any { it in n } && notReadings.none { it in n })
    }

    private fun garmin(n: String) =
        when {
            !n.endsWith(".json", true) -> null
            n.startsWith("UDSFile", true) -> "days"
            n.endsWith("_sleepData.json", true) -> "sleep"
            n.endsWith("_userBioMetrics.json", true) -> "body"
            else -> null
        }

    /**
     * "table", "json", "xml" or "zip" by the ending; "" for a kind that is never read; "?" for no ending, to be looked
     * at.
     */
    fun kindOf(name: String): String =
        when (val e = name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
            "csv",
            "tsv",
            "txt" -> "table"
            "json",
            "xml",
            "zip" -> e
            "" -> "?"
            else -> if (e.length > 5 || ' ' in e) "?" else ""
        }

    private const val NOTHING = "No readings KueHealth keeps"

    /** The first of a stream, without using it up. */
    private fun peek(s: BufferedInputStream, most: Int = 8192): ByteArray {
        s.mark(most + 1)
        val b = ByteArray(most)
        var n = 0
        while (n < most) {
            val r = s.read(b, n, most - n)
            if (r < 0) break
            n += r
        }
        s.reset()
        return b.copyOf(n)
    }

    /**
     * Whether a file begins as a zip does. 7 is the mark for one that could have been split in parts: Samsung's begin
     * so.
     */
    fun zipped(head: ByteArray) =
        head.size > 3 &&
            head[0] == 'P'.code.toByte() &&
            head[1] == 'K'.code.toByte() &&
            head[2].toInt() in listOf(3, 5, 7)

    /** Takes what it can from one file, whoever it is from, and answers for it in [Gather.used] or [Gather.left]. */
    fun take(path: String, input: InputStream, g: Gather) {
        val name = base(path)
        if (kindOf(name) == "" || kindOf(name) == "zip") {
            g.left += Left(name, "Not a kind of file with readings in it")
            return
        }
        val before = g.taken
        g.why = ""
        g.detail = ""
        val s = BufferedInputStream(input, 1 shl 16)
        val went = runCatching { read(path, s, g) }
        if (g.taken > before) {
            g.used += name
            if (g.why.isNotEmpty()) g.left += Left(name, g.why, g.detail)
        } else
            g.left +=
                Left(
                    name,
                    went.exceptionOrNull()?.let { "Damaged, or not what its name says" } ?: g.why.ifEmpty { NOTHING },
                    went.exceptionOrNull()?.toString()?.take(160) ?: g.detail,
                )
    }

    private fun read(path: String, s: BufferedInputStream, g: Gather) {
        val n = base(path)
        val head = peek(s)
        if (head.isEmpty()) {
            g.why = "Empty"
            return
        }
        val start = String(head, Charsets.UTF_8).trimStart('\uFEFF', ' ', '\n', '\r', '\t')
        when {
            start.startsWith("[") || start.startsWith("{") -> json(n, start, s, g)
            start.startsWith("<") -> if ("HealthData" in start) Apple(g).read(s) else g.why = NOTHING
            head.count { it.toInt() == 0 } > head.size / 3 * 2 ||
                (head.any { it.toInt() == 0 } && head[0].toInt() and 0xFE != 0xFE) ->
                g.why = "Not a kind of file with readings in it"
            else -> table(path, Table(s), g)
        }
    }

    /**
     * Takes what it can from a zip and the zips inside it. [passwords] are tried in turn when it is locked; throws
     * [Locked] when none open it. A locked zip whose list of contents shows nothing to do with health is left shut,
     * unless [ask].
     */
    fun zip(
        file: File,
        name: String,
        passwords: List<String>,
        g: Gather,
        ask: Boolean = false,
        stop: () -> Boolean = { false },
        deep: Int = 0,
        onFile: (String) -> Unit = {},
    ) {
        ZipFile(file).use { z ->
            val all = z.fileHeaders.filter { !it.isDirectory }
            if (all.isEmpty()) {
                g.left += Left(name, "Empty")
                return
            }
            if (all.any { it.isEncrypted }) {
                val few = all.filter { it.isEncrypted }.sortedBy { it.compressedSize }.take(3)
                if (!ask && all.none { likely(it.fileName) }) {
                    g.left += Left(name, "Locked, and nothing in it looks like health readings")
                    return
                }
                val right =
                    passwords.firstOrNull { p -> few.any { opens(z, it, p) } } ?: throw Locked(passwords.isNotEmpty())
                z.setPassword(right.toCharArray())
            }
            for (h in all) {
                if (stop()) return
                val inside = base(h.fileName)
                // Samsung's own folder of minute by minute detail: thousands of files the tables already sum up.
                if (fine(h.fileName)) {
                    g.left += FINE
                    continue
                }
                if (!g.fresh(inside, h.uncompressedSize)) {
                    g.left += Left(inside, "Already read")
                    continue
                }
                onFile(inside.substringBeforeLast('.'))
                if (kindOf(inside) == "zip" && deep < 2) {
                    val copy = File(file.path + ".$deep")
                    try {
                        z.getInputStream(h).use { a -> copy.outputStream().use { b -> a.copyTo(b, 1 shl 16) } }
                        zip(copy, inside, passwords, g, false, stop, deep + 1, onFile)
                    } catch (e: Locked) {
                        g.left += Left(inside, "Locked. Pick it by itself to give its password")
                    } catch (e: IOException) {
                        g.left += Left(inside, "Damaged")
                    } finally {
                        copy.delete()
                    }
                    continue
                }
                if (kindOf(inside) == "") {
                    g.left += Left(inside, "Not a kind of file with readings in it")
                    continue
                }
                try {
                    z.getInputStream(h).use { take(h.fileName, it, g) }
                } catch (e: IOException) {
                    if (g.used.lastOrNull() != inside && g.left.lastOrNull()?.name != inside)
                        g.left += Left(inside, "Damaged", e.toString().take(160))
                }
            }
        }
    }

    /** How many files in a zip are tables of readings by their names; nought when it can't be looked into. */
    fun tables(file: File): Int = runCatching {
        ZipFile(file).use { z ->
            z.fileHeaders.count {
                !it.isDirectory &&
                    !fine(it.fileName) &&
                    (samsung(it.fileName) != null ||
                        fitbitName.matches(base(it.fileName)) ||
                        garmin(base(it.fileName)) != null)
            }
        }
    }
        .getOrDefault(0)

    private fun opens(z: ZipFile, h: FileHeader, password: String): Boolean {
        if (password.isEmpty()) return false
        z.setPassword(password.toCharArray())
        // Read right through, as the older lock lets one wrong password in 256 past its first check.
        val s =
            try {
                z.getInputStream(h)
            } catch (e: IOException) {
                return false
            }
        return try {
            s.use {
                val b = ByteArray(8192)
                while (it.read(b) >= 0) {
                    /* nothing is kept */
                }
            }
            true
        } catch (e: IOException) {
            // The newer lock (AES) has already said yes, so a fault after that is the file's, not the password's.
            h.encryptionMethod == net.lingala.zip4j.model.enums.EncryptionMethod.AES
        }
    }

    /** The left out in as few lines as will do: a folder or a reason with many files is one line. */
    fun gathered(left: List<Left>): List<Left> =
        left
            .groupBy { it.name to it.why }
            .map { (k, l) ->
                Left(
                    k.first + if (l.size > 1) " (" + Sums.count(l.size.toLong()) + " files)" else "",
                    k.second,
                    l.first().detail,
                    l.any { it.first },
                )
            }

    // Tables

    /**
     * A table read a row at a time, however long. A field is cut at [KEEP] letters: Samsung packs whole days of detail
     * into one.
     */
    class Table(input: InputStream) {
        private val r: Reader
        private val buf = CharArray(1 shl 16)
        private var at = 0
        private var end = 0
        private var gap = ','
        /** Quotes inside a field written \" rather than "". */
        private var slashed = false
        private val held = ArrayDeque<List<String>>()

        /** The first rows, handed out again by [row] afterwards. */
        fun first(n: Int): List<List<String>> {
            while (held.size < n) held.addLast(take() ?: break)
            return held.toList()
        }

        fun row(): List<String>? = held.removeFirstOrNull() ?: take()

        init {
            val s = BufferedInputStream(input, 1 shl 16)
            s.mark(4)
            val a = s.read()
            val b = s.read()
            val c = s.read()
            s.reset()
            val set =
                when {
                    a == 0xFF && b == 0xFE -> {
                        s.read()
                        s.read()
                        Charsets.UTF_16LE
                    }
                    a == 0xFE && b == 0xFF -> {
                        s.read()
                        s.read()
                        Charsets.UTF_16BE
                    }
                    a == 0xEF && b == 0xBB && c == 0xBF -> {
                        s.read()
                        s.read()
                        s.read()
                        Charsets.UTF_8
                    }
                    else -> Charsets.UTF_8
                }
            r = InputStreamReader(s, set)
            fill()
            // What parts the columns: whichever is commonest in the first few lines, outside quotes.
            var quoted = false
            var lines = 0
            val n = HashMap<Char, Int>()
            for (i in 0 until minOf(end, 8000)) {
                val ch = buf[i]
                if (ch == '"') quoted = !quoted
                else if (!quoted) {
                    if (ch == '\n' && ++lines == 3) break
                    if (ch in ",;\t|") n.merge(ch, 1) { x, y -> x + y }
                }
            }
            n.maxByOrNull { it.value }?.let { gap = it.key }
            slashed = String(buf, 0, end).let { "{\\\"" in it || "[\\\"" in it || "\\\":" in it }
        }

        private fun fill(): Boolean {
            at = 0
            end = 0
            while (end < 8000) {
                val n = r.read(buf, end, buf.size - end)
                if (n < 0) break
                end += n
            }
            return end > 0
        }

        private fun next(): Int {
            if (at >= end && !fill()) return -1
            return buf[at++].code
        }

        private fun peek(): Int {
            if (at >= end && !fill()) return -1
            return buf[at].code
        }

        private fun take(): List<String>? {
            var c = next()
            while (c == '\r'.code || c == '\n'.code) c = next()
            if (c < 0) return null
            val out = ArrayList<String>()
            val f = StringBuilder()
            var quoted = false
            var began = false
            // How deep in brackets an unquoted field is: its commas are its own.
            var deep = 0
            while (true) {
                val ch = c.toChar()
                if (quoted) {
                    if (c < 0) break
                    if (slashed && ch == '\\' && peek() == '"'.code) {
                        next()
                        if (f.length < KEEP) f.append('"')
                    } else if (ch == '"') {
                        if (peek() == '"'.code) {
                            next()
                            if (f.length < KEEP) f.append('"')
                        } else quoted = false
                    } else if (f.length < KEEP) f.append(ch)
                } else if (c < 0 || ch == '\n') break
                else if (ch == gap && deep <= 0) {
                    out += f.toString().trim()
                    f.setLength(0)
                    began = false
                    deep = 0
                } else if (ch == '"' && !began) {
                    quoted = true
                    began = true
                } else if (ch != '\r') {
                    if ((ch == '[' || ch == '{') && (!began || deep > 0)) deep++
                    else if ((ch == ']' || ch == '}') && deep > 0) deep--
                    if (ch != ' ') began = true
                    if (f.length < KEEP) f.append(ch)
                }
                c = next()
            }
            out += f.toString().trim()
            return out
        }

        companion object {
            const val KEEP = 400
        }
    }

    /**
     * A heading: its plain name ("com.samsung.health.weight.start_time" is "starttime") and its separate words, for
     * units.
     */
    private class Head(text: String) {
        val name =
            norm(
                    if (text.startsWith("com.", true)) text.substringAfterLast('.')
                    else text.replace(Regex("\\(.*\\)"), "")
                )
                .ifEmpty { norm(text) }
        val words = text.lowercase(Locale.ROOT).split(Regex("[^a-z0-9%]+")).filter { it.isNotEmpty() }
    }

    private class Heads(row: List<String>) {
        val list = row.map { Head(it) }

        fun exact(vararg names: String): Int =
            names.firstNotNullOfOrNull { n -> list.indexOfFirst { it.name == n }.takeIf { it >= 0 } } ?: -1

        fun has(vararg parts: String, not: List<String> = emptyList()): Int =
            parts.firstNotNullOfOrNull { p ->
                list.indexOfFirst { h -> p in h.name && not.none { it in h.name } }.takeIf { it >= 0 }
            } ?: -1

        fun word(i: Int, vararg w: String) = i >= 0 && list[i].words.any { it in w }

        val offset = has("timeoffset", "utcoffset", "timezone", "offset")
        var time: Int =
            exact(
                    "starttime",
                    "daytime",
                    "measuredtime",
                    "measurementtime",
                    "datetime",
                    "timestamp",
                    "date",
                    "day",
                    "time",
                    "from",
                    "start",
                    "startdate",
                    "calendardate",
                )
                .takeIf { it >= 0 }
                ?: has("starttime", "daytime", "measuredtime", "measurementtime", "startdate", "timestamp").takeIf {
                    it >= 0
                }
                ?: has(
                        "time",
                        "date",
                        not =
                            listOf("end", "update", "create", "modif", "offset", "zone", "exercise", "active", "total"),
                    )
                    .takeIf { it >= 0 }
                ?: exact("createtime")
        val end: Int = exact("endtime", "to", "end", "enddate").takeIf { it >= 0 } ?: has("endtime", "enddate")
    }

    /** A time read from a table: the moment, and the day it was where the person was. */
    class Moment(val at: Instant, val day: LocalDate)

    private val plain =
        Regex(
            "^(\\d{4})[-/.](\\d{1,2})[-/.](\\d{1,2})(?:[T ]+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?:[.,]\\d+)?)?\\s*(Z|UTC|GMT|[+-]\\d{2}:?\\d{2})?$"
        )
    private val slashed =
        Regex(
            "^(\\d{1,2})[/.-](\\d{1,2})[/.-](\\d{4}|\\d{2})(?:[T ,]+(\\d{1,2}):(\\d{2})(?::(\\d{2}))?\\s*([AaPp][Mm])?)?$"
        )

    /**
     * "2021-03-04 07:10:00.000", "2021-03-04T07:10:00Z", 1614841800000, "04/03/2021 07:10". [offset]: "UTC+0100" or
     * milliseconds. Without one, a plain time is [utc] or the phone's own. [monthFirst]: how "04/03/2021" is meant.
     */
    fun moment(text: String, offset: String, zone: ZoneId, utc: Boolean, monthFirst: Boolean = false): Moment? =
        runCatching {
            val t = text.trim()
            val shift = shift(offset)
            fun of(at: Instant) = Moment(at, at.atZone(shift ?: zone).toLocalDate())
            if (t.isNotEmpty() && t.all { it.isDigit() }) {
                // "20210304" is a day; anything longer counts from 1970.
                if (t.length == 8)
                    return@runCatching LocalDate.parse(t, DateTimeFormatter.BASIC_ISO_DATE).let {
                        Moment(it.atStartOfDay(zone).toInstant(), it)
                    }
                if (t.length == 14 || t.length == 17)
                    return@runCatching of(
                        LocalDateTime.parse(t.take(14), DateTimeFormatter.ofPattern("yyyyMMddHHmmss")).let {
                            if (utc) it.toInstant(ZoneOffset.UTC) else it.atZone(zone).toInstant()
                        }
                    )
                val n = t.toLong()
                return@runCatching if (n > 100_000_000_000L) of(Instant.ofEpochMilli(n))
                else if (n > 600_000_000L) of(Instant.ofEpochSecond(n)) else null
            }
            // 1552348800000.0 and 1.5523488E12.
            if (t.all { it.isDigit() || it in ".Ee+" } && ('.' in t || 'E' in t || 'e' in t))
                t.toDoubleOrNull()
                    ?.takeIf { it in 1e11..1e13 }
                    ?.let {
                        return@runCatching of(Instant.ofEpochMilli(it.toLong()))
                    }
            val p = plain.find(t)
            val s = if (p == null) slashed.find(t) else null
            if (p == null && s == null) return@runCatching worded(t, zone, utc)?.let { of(it) }
            fun num(x: String) = if (x.isEmpty()) 0 else x.toInt()
            val g = (p ?: s!!).groupValues
            val date =
                if (p != null) LocalDate.of(g[1].toInt(), g[2].toInt(), g[3].toInt())
                else
                    LocalDate.of(
                        g[3].toInt().let { if (it < 100) 2000 + it else it },
                        g[if (monthFirst) 1 else 2].toInt(),
                        g[if (monthFirst) 2 else 1].toInt(),
                    )
            if (g[4].isEmpty()) return@runCatching Moment(date.atStartOfDay(zone).toInstant(), date)
            var hour = num(g[4])
            if (s != null && g[7].isNotEmpty()) hour = hour % 12 + if (g[7].equals("pm", true)) 12 else 0
            val local = date.atTime(hour, num(g[5]), num(g[6]))
            val own =
                if (p != null && g[7].isNotEmpty())
                    (if (g[7][0] in "+-")
                        ZoneOffset.of(if (':' in g[7]) g[7] else g[7].take(3) + ":" + g[7].takeLast(2))
                    else ZoneOffset.UTC)
                else null
            when {
                own != null -> of(local.toInstant(own))
                utc -> of(local.toInstant(ZoneOffset.UTC))
                else -> of(local.atZone(zone).toInstant())
            }
        }
        .getOrNull()

    private val worded =
        Regex(
            "^(?:[A-Za-z]{3,9},? )?(?:([A-Za-z]{3,9})\\.? (\\d{1,2})|(\\d{1,2})[ -]([A-Za-z]{3,9})\\.?),?(?:[ -](\\d{4}),?)?(?: (\\d{1,2}):(\\d{2})(?::(\\d{2}))?(?:\\.\\d+)? ?([AaPp][Mm])?)?(?: ([A-Z]{3,4}|[+-]\\d{4}))?(?: (\\d{4}))?$"
        )
    private val months = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

    /** A moment written out in words, whichever way round the day and the month are, with or without its time. */
    private fun worded(t: String, zone: ZoneId, utc: Boolean): Instant? {
        val g = worded.find(t)?.groupValues ?: return null
        val month = months.indexOf((g[1] + g[4]).take(3).lowercase(Locale.ROOT)).takeIf { it >= 0 } ?: return null
        val year = (g[5].ifEmpty { g[11] }).toIntOrNull() ?: return null
        var hour = g[6].toIntOrNull() ?: 0
        if (g[9].isNotEmpty()) hour = hour % 12 + if (g[9].equals("pm", true)) 12 else 0
        val local =
            LocalDate.of(year, month + 1, (g[2] + g[3]).toInt())
                .atTime(hour, g[7].toIntOrNull() ?: 0, g[8].toIntOrNull() ?: 0)
        val own =
            when {
                g[10] in listOf("UTC", "GMT") -> ZoneOffset.UTC
                g[10].isNotEmpty() && g[10][0] in "+-" -> shift(g[10])
                else -> null
            }
        return if (own != null) local.toInstant(own)
        else if (utc) local.toInstant(ZoneOffset.UTC) else local.atZone(zone).toInstant()
    }

    /** "UTC+0100", "+01:00" or milliseconds. */
    private fun shift(t: String): ZoneOffset? = runCatching {
        val s = t.trim().removePrefix("UTC").removePrefix("GMT")
        if (s.isEmpty()) return@runCatching null
        s.toLongOrNull()
            ?.takeIf { s.length > 5 || it == 0L }
            ?.let {
                return@runCatching ZoneOffset.ofTotalSeconds((it / 1000).toInt())
            }
        val d = s.filter { it.isDigit() }
        val h = d.take(2).toInt()
        val m = d.drop(2).take(2).ifEmpty { "0" }.toInt()
        ZoneOffset.ofTotalSeconds((h * 60 + m) * 60 * if (s[0] == '-') -1 else 1)
    }
        .getOrNull()

    /**
     * A whole day's date. Samsung writes the day's own midnight as if it were UTC; some files write the real one, so
     * the nearest is taken.
     */
    private fun wholeDay(text: String): LocalDate? {
        val t = text.trim()
        if (
            t.isNotEmpty() &&
                t.all { it.isDigit() || it in ".Ee+" } &&
                t.length > 8 &&
                t.length != 14 &&
                !plain.matches(t) &&
                !slashed.matches(t)
        )
            return moment(t, "", ZoneOffset.UTC, true)?.at?.plusSeconds(43_200)?.atZone(ZoneOffset.UTC)?.toLocalDate()
        val m = moment(t, "", ZoneOffset.UTC, true) ?: return null
        return m.at.plusSeconds(if (m.at.epochSecond % 86_400 == 0L) 0 else 43_200).atZone(ZoneOffset.UTC).toLocalDate()
    }

    private fun List<String>.of(i: Int) = getOrNull(i).orEmpty()

    private fun List<String>.num(i: Int): Double? = getOrNull(i)?.trim()?.toDoubleOrNull()?.takeIf { it.isFinite() }

    /** A cell's shape with its figures hidden: "9999-99-99 99:99". Enough to mend a date KueHealth can't read. */
    private fun shape(t: String) = t.take(40).map { if (it.isDigit()) '9' else it }.joinToString("")

    /**
     * The heading row among the first few, as what [pick] made of it, with the rows up to it used up. Null leaves the
     * table as it was.
     */
    private fun <T : Any> heads(t: Table, pick: (Heads) -> T?): Pair<Heads, T>? {
        val rows = t.first(15)
        for ((i, row) in rows.withIndex()) {
            val h = Heads(row)
            // No column says when: the first that holds dates will do, but not when a row was made or changed.
            if (h.time < 0) {
                val after = rows.drop(i + 1).filter { it.size > 1 }
                if (row.none { it.toDoubleOrNull() != null })
                    h.time =
                        row.indices.firstOrNull { c ->
                            after.isNotEmpty() &&
                                h.list[c].name.let { n -> LATER.none { it in n } } &&
                                after.all { r -> (wholeDay(r.of(c))?.year ?: 0) in 1990..2100 }
                        } ?: -1
            }
            pick(h)?.let {
                repeat(i + 1) { t.row() }
                return h to it
            }
        }
        return null
    }

    private val LATER = listOf("create", "update", "modif", "regist", "end")

    /** A table: by its name when that is one KueHealth knows, else by its columns. */
    private fun table(path: String, t: Table, g: Gather) {
        val kind = samsung(path)
        // Column names only, with any figures hidden.
        val names =
            t.first(4)
                .maxByOrNull { it.size }
                .orEmpty()
                .joinToString(",") { shape(it.substringAfterLast('.')) }
                .take(400)
        if (kind != null && samsungTable(kind, t, g)) return
        val n = norm(base(path).substringBeforeLast('.'))
        val folder = norm(path.replace('\\', '/').substringBeforeLast('/', "").substringAfterLast('/'))
        // In Samsung's zip each file sits in a folder of its own name; the kinds not known by name aren't readings.
        if (
            kind == null &&
                (notReadings.any { it in n } ||
                    n.startsWith("comsamsung") ||
                    (folder.isNotEmpty() && folder == n && !likely(path)))
        ) {
            g.why = NOTHING
            g.detail = names
            return
        }
        if (!columns(path, t, g)) {
            g.why = if (kind != null || likely(path)) "Its columns are new to KueHealth" else NOTHING
            g.detail = names
        }
    }

    /** False when its columns can't be made out. */
    private fun samsungTable(kind: String, t: Table, g: Gather): Boolean {
        val from = SAMSUNG
        class Cols(val a: Int, val b: Int = -1, val c: Int = -1)
        val (h, k) =
            heads(t) { h ->
                if (h.time < 0) return@heads null
                when (kind) {
                    "trend",
                    "pedometer",
                    "activity" ->
                        h.exact("stepcount", "count", "steps", "totalsteps", "totalstepcount", "stepcnt", "totalstep")
                            .let {
                                if (it >= 0) it
                                else
                                    h.has(
                                        "stepcount",
                                        "count",
                                        "step",
                                        not = listOf("run", "walk", "goal", "target", "healthy"),
                                    )
                            }
                            .let {
                                Cols(
                                    it,
                                    h.has("distance"),
                                    if (kind == "activity") h.exact("calorie", "calories") else h.exact("sourcetype"),
                                )
                            }
                    "sleep" -> Cols(h.end)
                    "stage" ->
                        Cols(
                            h.exact("stage").let { if (it >= 0) it else h.has("stage", not = listOf("id")) },
                            h.end,
                            h.has("sleepid"),
                        )
                    "heart" ->
                        Cols(
                            h.exact("heartrate", "bpm", "mean", "average").let {
                                if (it >= 0) it else h.has("heartrate", not = listOf("min", "max", "sample"))
                            },
                            h.exact("min").let { if (it >= 0) it else h.has("min", not = listOf("minute")) },
                            h.exact("max").let { if (it >= 0) it else h.has("max") },
                        )
                    "weight" ->
                        Cols(
                            h.exact("weight").let {
                                if (it >= 0) it else h.has("weight", not = listOf("goal", "target", "unit"))
                            }
                        )
                    "pressure" -> Cols(h.has("systolic"), h.has("diastolic")).takeIf { it.b >= 0 }
                    "oxygen" ->
                        Cols(
                            h.exact("spo2", "oxygensaturation").let {
                                if (it >= 0) it else h.has("spo2", "oxygen", "saturation", not = listOf("min", "max"))
                            }
                        )
                    "sugar" -> Cols(h.exact("glucose").let { if (it >= 0) it else h.has("glucose", "sugar") })
                    "water" ->
                        Cols(
                            h.exact("amount").let {
                                if (it >= 0) it else h.has("amount", "water", not = listOf("unit"))
                            }
                        )
                    "exercise" -> Cols(h.exact("duration").let { if (it >= 0) it else h.has("duration") }, h.end)
                    else ->
                        Cols(
                            h.exact("activecalorie", "activecalories").let { if (it >= 0) it else h.has("activecalor") }
                        )
                }?.takeIf { it.a >= 0 }
            } ?: return false
        var rows = 0
        var date = ""
        var used = 0
        val sleeps = ArrayList<Triple<String, Instant, Instant>>()
        while (true) {
            val r = t.row() ?: break
            if (r.all { it.isEmpty() }) continue
            rows++
            if (date.isEmpty()) date = r.of(h.time)
            if (kind in listOf("trend", "pedometer", "activity", "calories")) {
                val d = wholeDay(r.of(h.time)) ?: continue
                used++
                if (kind == "calories") {
                    g.whole(from, "CALORIES", d, Gather.Who(2, "burned"), r.num(k.a) ?: 0.0)
                    continue
                }
                // Samsung's own settled count (-2) comes first, then each device's.
                val who =
                    when (kind) {
                        "trend" -> if (r.num(k.c) == -2.0) Gather.Who(3, "all") else Gather.Who(2, r.of(k.c))
                        "pedometer" -> Gather.Who(1, "pedometer")
                        else -> Gather.Who(0, "activity")
                    }
                g.whole(from, "STEPS", d, who, r.num(k.a) ?: 0.0)
                g.whole(from, "METRES", d, who, r.num(k.b) ?: 0.0)
                if (kind == "activity") g.whole(from, "CALORIES", d, Gather.Who(1, "activity"), r.num(k.c) ?: 0.0)
                continue
            }
            val m = moment(r.of(h.time), r.of(h.offset), g.zone, true) ?: continue
            used++
            fun end(i: Int) = moment(r.of(i), r.of(h.offset), g.zone, true)?.at
            when (kind) {
                "sleep" -> end(k.a)?.let { g.sleep(from, Session(m.at, it, emptyList(), "")) }
                "stage" -> end(k.b)?.let { e -> stageOf(r.of(k.a))?.let { s -> g.stage(m.at, e, s) } }
                "heart" -> r.num(k.a)?.let { g.beat(from, m.day, it, r.num(k.b), r.num(k.c)) }
                "weight" -> r.num(k.a)?.let { g.spot(from, "WEIGHT", m.at, it) }
                "pressure" -> g.spot(from, "PRESSURE", m.at, r.num(k.a) ?: 0.0, r.num(k.b) ?: 0.0)
                "oxygen" -> r.num(k.a)?.let { g.spot(from, "OXYGEN", m.at, it) }
                "sugar" -> r.num(k.a)?.let { g.spot(from, "SUGAR", m.at, sugar(it, h, k.a)) }
                "water" -> g.add(from, "WATER", m.day, Gather.Who(0, "water"), r.num(k.a) ?: 0.0, m.at.toEpochMilli())
                "exercise" -> {
                    val whole = end(k.b)?.let { (it.toEpochMilli() - m.at.toEpochMilli()) / 60_000.0 }
                    val told = (r.num(k.a) ?: 0.0) / 60_000
                    val min = if (whole != null && (told <= 0 || told > whole + 1)) whole else told
                    if (min in 0.5..1440.0)
                        g.add(from, "EXERCISE", m.day, Gather.Who(0, "exercise"), min, m.at.toEpochMilli())
                }
            }
        }
        if (rows == 0) g.why = "Empty: headings but no readings"
        else if (used == 0) {
            g.why = "Its dates are written in a way new to KueHealth"
            g.detail = "date like " + shape(date) + " in " + h.list[h.time].name
        } else {
            g.why = ""
            g.detail = ""
        }
        return true
    }

    private fun stageOf(t: String): Int? =
        when (t.trim().substringBefore('.').lowercase(Locale.ROOT)) {
            "40001",
            "awake",
            "wake" -> Sums.AWAKE
            "40002",
            "light",
            "asleep",
            "restless" -> Sums.LIGHT
            "40003",
            "deep" -> Sums.DEEP
            "40004",
            "rem" -> Sums.REM
            else -> null
        }

    /**
     * Blood sugar in mmol/L. The two units never overlap in a living person: 35 mmol/L is 630 mg/dL, and 35 mg/dL is 2.
     */
    private fun sugar(v: Double, h: Heads?, i: Int) =
        if (h?.word(i, "mmol") == true) v else if (h?.word(i, "mg") == true || v > 35) v / 18.016 else v

    /**
     * Any table: whichever columns it recognises. A weight without its unit is left out rather than guessed. False:
     * none.
     */
    private fun columns(path: String, t: Table, g: Gather): Boolean {
        val file = norm(base(path).substringBeforeLast('.'))
        class Cols(val h: Heads) {
            val value = h.exact("value")

            private fun named(word: String, i: Int) = if (i >= 0) i else if (word in file) value else -1

            val steps =
                named(
                    "steps",
                    h.exact(
                        "steps",
                        "stepcount",
                        "totalsteps",
                        "stepstotal",
                        "dailysteps",
                        "stepcnt",
                        "numberofsteps",
                        "stepcountcount",
                    ),
                )
            val weight = h.exact("weight", "weightkg", "weightlb", "weightlbs", "bodyweight", "bodyweightkg")
            val upper = h.has("systolic")
            val lower = h.has("diastolic")
            val resting = h.has("restingheart", "restinghr")
            val heart =
                h.exact(
                    "heartrate",
                    "bpm",
                    "beatsperminute",
                    "heartratebpm",
                    "avgheartrate",
                    "averageheartrate",
                    "pulse",
                    "pulserate",
                )
            val oxygen = h.has("spo2", "oxygensaturation", "bloodoxygen", not = listOf("min", "max"))
            val sugar = h.has("glucose", "bloodsugar")
            val water = h.exact("water", "waterml", "waterintake")
            val far = h.exact("distance", "distancekm", "distancem", "distancemiles", "totaldistance")
            val sleep = if ("sleep" in file) h.end else -1
            val who = h.exact("datasource", "source", "sourcename", "device", "app")
            val any
                get() = listOf(steps, weight, upper, resting, heart, oxygen, sugar, water, sleep).any { it >= 0 }
        }
        val (h, k) = heads(t) { x -> if (x.time < 0) null else Cols(x).takeIf { it.any } } ?: return false
        val from =
            when {
                "googledata" in norm(path) || "fitbit" in norm(path) || "googlehealth" in norm(path) -> FITBIT
                "withings" in norm(path) ||
                    h.exact("fatmass", "bonemass", "hydration") >= 0 ||
                    file.startsWith("aggregates") ||
                    (file == "bp" && k.upper >= 0) -> WITHINGS
                else -> OTHER
            }
        // "04/03/2021" can be read two ways: any day past the 12th in the file settles it, else how the phone's country
        // writes it.
        val rows = ArrayList<List<String>>()
        while (rows.size < 2_000_000) rows += t.row() ?: break
        var monthFirst = Locale.getDefault().country == "US"
        for (r in rows) {
            val s = slashed.find(r.of(h.time)) ?: continue
            if (s.groupValues[1].toInt() > 12) {
                monthFirst = false
                break
            }
            if (s.groupValues[2].toInt() > 12) {
                monthFirst = true
                break
            }
        }
        val kg = h.word(k.weight, "kg", "kgs", "kilograms") || h.list.getOrNull(k.weight)?.name?.endsWith("kg") == true
        val lb =
            h.word(k.weight, "lb", "lbs", "pounds") ||
                h.list.getOrNull(k.weight)?.name.orEmpty().let { it.endsWith("lb") || it.endsWith("lbs") }
        val unit = h.exact("unit", "weightunit", "units")
        val metres =
            when {
                h.word(k.far, "km") || k.far >= 0 && h.list[k.far].name.endsWith("km") -> 1000.0
                h.word(k.far, "mi", "miles") || k.far >= 0 && h.list[k.far].name.endsWith("miles") -> 1609.344
                h.word(k.far, "m", "metres", "meters") || k.far >= 0 && h.list[k.far].name == "distancem" -> 1.0
                else -> 0.0
            }
        var noUnit = false
        for (r in rows) {
            val m = moment(r.of(h.time), r.of(h.offset), g.zone, h.offset >= 0, monthFirst) ?: continue
            val who = Gather.Who(0, "table " + r.of(k.who))
            // A day given once is the day's total; a moment is one part of it.
            val part = m.at.takeIf { r.of(h.time).trim().length > 10 }?.toEpochMilli()
            fun sum(what: String, v: Double?) {
                if (v != null) {
                    if (part == null) g.whole(from, what, m.day, who, v) else g.add(from, what, m.day, who, v, part)
                }
            }
            val noon = if (part == null) m.day.atTime(12, 0).atZone(g.zone).toInstant() else m.at
            sum("STEPS", r.num(k.steps))
            if (metres > 0) sum("METRES", r.num(k.far)?.let { it * metres })
            sum(
                "WATER",
                r.num(k.water)?.let {
                    if (h.word(k.water, "oz")) it * 29.5735
                    else if (h.word(k.water, "l", "litres", "liters")) it * 1000 else it
                },
            )
            r.num(k.weight)?.let { w ->
                val u = r.of(unit).lowercase(Locale.ROOT)
                if (kg || u.startsWith("kg")) g.spot(from, "WEIGHT", noon, w)
                else if (lb || u.startsWith("lb")) g.spot(from, "WEIGHT", noon, w / 2.2046226) else noUnit = true
            }
            if (k.lower >= 0) g.spot(from, "PRESSURE", noon, r.num(k.upper) ?: 0.0, r.num(k.lower) ?: 0.0)
            r.num(k.resting)?.let { if (it in 25.0..150.0) g.whole(from, "RESTING", m.day, who, it) }
            if (k.upper < 0) r.num(k.heart)?.let { g.beat(from, m.day, it) }
            r.num(k.oxygen)?.let { g.spot(from, "OXYGEN", noon, if (it <= 1) it * 100 else it) }
            r.num(k.sugar)?.let { g.spot(from, "SUGAR", noon, sugar(it, h, k.sugar)) }
            if (k.sleep >= 0)
                moment(r.of(k.sleep), r.of(h.offset), g.zone, h.offset >= 0, monthFirst)?.let {
                    g.sleep(from, Session(m.at, it.at, emptyList(), ""))
                }
        }
        if (noUnit) g.why = "Weight left out: no unit. Name the column Weight (kg) or Weight (lb)"
        else if (rows.isNotEmpty() && rows.none { moment(it.of(h.time), "", g.zone, true, monthFirst) != null }) {
            g.why = "Its dates are written in a way new to KueHealth"
            g.detail = "date like " + shape(rows.first().of(h.time))
        }
        return true
    }

    // Fitbit and Garmin

    /** Each thing in a list, one at a time, so a file of any length fits. */
    private fun each(input: InputStream, use: (JsonObject) -> Unit) {
        val r = JsonReader(InputStreamReader(input, Charsets.UTF_8))
        if (r.peek() != JsonToken.BEGIN_ARRAY) {
            (JsonParser.parseReader(r) as? JsonObject)?.let(use)
            return
        }
        r.beginArray()
        while (r.hasNext()) (JsonParser.parseReader(r) as? JsonObject)?.let { o -> runCatching { use(o) } }
        r.endArray()
    }

    private fun JsonObject.text(k: String): String = get(k)?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()

    private fun JsonObject.num(k: String): Double? = text(k).toDoubleOrNull()

    private fun JsonObject.inside(k: String): JsonObject? = get(k) as? JsonObject

    /** Which place's list it is: by its name when that is telling, else by the names of what is in it. */
    private fun json(name: String, start: String, input: InputStream, g: Gather) {
        fun has(vararg k: String) = k.all { "\"$it\"" in start }
        val kind = garmin(name)
        val dated = has("dateTime", "value")
        when {
            kind != null -> garmin(kind, input, g)
            fitbitName.matches(name) -> fitbit(name.substringBefore('-').lowercase(Locale.ROOT), input, g)
            has("calendarDate", "totalSteps") -> garmin("days", input, g)
            has("sleepStartTimestampGMT") -> garmin("sleep", input, g)
            has("logId", "startTime", "levels") -> fitbit("sleep", input, g)
            has("logId", "weight", "bmi") -> fitbit("weight", input, g)
            dated && has("bpm") -> fitbit("heart_rate", input, g)
            dated && name.startsWith("steps", true) -> fitbit("steps", input, g)
            else -> {
                g.why = NOTHING
                g.detail =
                    "json: " +
                        Regex("\"([A-Za-z_]{2,30})\"\\s*:")
                            .findAll(start)
                            .map { it.groupValues[1] }
                            .distinct()
                            .take(12)
                            .joinToString(",")
            }
        }
    }

    private val short = DateTimeFormatter.ofPattern("MM/dd/yy HH:mm:ss", Locale.US)

    private fun fitbit(name: String, input: InputStream, g: Gather) {
        val from = FITBIT
        val who = Gather.Who(0, "fitbit")
        // Fitbit writes counts in UTC and sleep in the person's own time.
        fun at(t: String) = LocalDateTime.parse(t, short).toInstant(ZoneOffset.UTC)
        fun day(i: Instant) = i.atZone(g.zone).toLocalDate()
        fun local(t: String) = LocalDateTime.parse(t).atZone(g.zone).toInstant()
        var noUnit = 0
        when (name) {
            "steps" ->
                each(input) { o ->
                    o.num("value")?.let {
                        if (it > 0)
                            at(o.text("dateTime")).let { t -> g.add(from, "STEPS", day(t), who, it, t.toEpochMilli()) }
                    }
                }
            "heart_rate" ->
                each(input) { o ->
                    o.inside("value")?.let { v ->
                        if ((v.num("confidence") ?: 1.0) > 0)
                            v.num("bpm")?.let { g.beat(from, day(at(o.text("dateTime"))), it) }
                    }
                }
            "resting_heart_rate" ->
                each(input) { o ->
                    o.inside("value")?.num("value")?.let {
                        if (it in 25.0..150.0)
                            g.whole(
                                from,
                                "RESTING",
                                LocalDateTime.parse(o.text("dateTime"), short).toLocalDate(),
                                who,
                                it,
                            )
                    }
                }
            "exercise" ->
                each(input) { o ->
                    o.num("duration")?.let { ms ->
                        at(o.text("startTime")).let { t ->
                            if (ms / 60_000 in 0.5..1440.0)
                                g.add(from, "EXERCISE", day(t), who, ms / 60_000, t.toEpochMilli())
                        }
                    }
                }
            "weight" ->
                each(input) { o ->
                    val w = o.num("weight") ?: return@each
                    val bmi = o.num("bmi") ?: 0.0
                    // The file never says kilograms or pounds. Its own BMI does: weight over BMI is height squared, 1.9
                    // to 4.2 for a person in kilograms, and 2.2 times that in pounds.
                    if (bmi <= 0) {
                        noUnit++
                        return@each
                    }
                    g.spot(
                        from,
                        "WEIGHT",
                        LocalDateTime.parse(o.text("date") + " " + o.text("time"), short).atZone(g.zone).toInstant(),
                        if (w / bmi > 4.25) w / 2.2046226 else w,
                    )
                }
            "sleep" ->
                each(input) { o ->
                    val stages =
                        (o.inside("levels")?.getAsJsonArray("data"))
                            ?.mapNotNull { e ->
                                val s = e.asJsonObject
                                val a = local(s.text("dateTime"))
                                stageOf(s.text("level"))?.let {
                                    Stage(it, a, a.plusSeconds((s.num("seconds") ?: 0.0).toLong()))
                                }
                            }
                            .orEmpty()
                    // The older kind of record only knows asleep or awake, so it has no light sleep to show.
                    val known = stages.any { it.type == Sums.DEEP || it.type == Sums.REM }
                    g.sleep(
                        from,
                        Session(
                            local(o.text("startTime")),
                            local(o.text("endTime")),
                            if (known) stages else stages.filter { it.type == Sums.AWAKE },
                            "",
                        ),
                    )
                }
        }
        if (noUnit > 0) g.why = "$noUnit weights with no unit left out"
    }

    private fun garmin(kind: String, input: InputStream, g: Gather) {
        val from = GARMIN
        val who = Gather.Who(0, "garmin")
        fun day(e: JsonElement?): LocalDate? {
            val t = if (e is JsonObject) e.text("date") else e?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            return runCatching { LocalDate.parse(t.take(10)) }.getOrNull()
                ?: runCatching {
                    LocalDate.parse(
                        t.split(" ").take(3).joinToString(" "),
                        DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US),
                    )
                }
                    .getOrNull()
        }
        fun gmt(t: String) =
            if (t.isEmpty()) null else runCatching { LocalDateTime.parse(t).toInstant(ZoneOffset.UTC) }.getOrNull()
        each(input) { o ->
            when (kind) {
                "days" ->
                    day(o.get("calendarDate"))?.let { d ->
                        g.whole(from, "STEPS", d, who, o.num("totalSteps") ?: 0.0)
                        g.whole(from, "METRES", d, who, o.num("totalDistanceMeters") ?: 0.0)
                        g.whole(from, "CALORIES", d, who, o.num("activeKilocalories") ?: 0.0)
                        o.num("restingHeartRate")?.let { if (it in 25.0..150.0) g.whole(from, "RESTING", d, who, it) }
                    }
                "sleep" -> {
                    val a = gmt(o.text("sleepStartTimestampGMT"))
                    val b = gmt(o.text("sleepEndTimestampGMT"))
                    if (a != null && b != null) {
                        // Garmin gives each stage's total, not when it was, so they are laid end to end.
                        var t = a
                        val stages =
                            listOf(
                                    Sums.DEEP to "deepSleepSeconds",
                                    Sums.LIGHT to "lightSleepSeconds",
                                    Sums.REM to "remSleepSeconds",
                                    Sums.AWAKE to "awakeSleepSeconds",
                                )
                                .mapNotNull { (s, k) ->
                                    o.num(k)
                                        ?.toLong()
                                        ?.takeIf { it > 0 }
                                        ?.let { n ->
                                            val from0 = t!!
                                            t = from0.plusSeconds(n)
                                            Stage(s, from0, t!!)
                                        }
                                }
                        g.sleep(from, Session(a, b, stages, ""))
                    }
                }
                "body" ->
                    day(o.inside("metaData")?.get("calendarDate"))?.let { d ->
                        // Garmin keeps grams.
                        o.inside("weight")?.num("weight")?.let {
                            g.spot(from, "WEIGHT", d.atTime(12, 0).atZone(g.zone).toInstant(), it / 1000)
                        }
                    }
            }
        }
    }

    // Apple Health

    /**
     * Apple's one long file. Read as a run of tags rather than by Android's XML reader, which stops at a mistake Apple
     * has left in the file's own heading since iOS 16.
     */
    private class Apple(val g: Gather) {
        private val from = APPLE
        private val upper = HashMap<Long, Double>()
        private val lower = HashMap<Long, Double>()
        private val times = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss Z", Locale.US)

        private fun time(t: String?): Instant? = t?.let {
            runCatching { OffsetDateTime.parse(it, times).toInstant() }.getOrNull()
        }

        private fun day(i: Instant) = i.atZone(g.zone).toLocalDate()

        fun read(input: InputStream) {
            val r = InputStreamReader(input, Charsets.UTF_8).buffered(1 shl 16)
            val tag = StringBuilder()
            var seen = 0L
            while (true) {
                var c = r.read()
                while (c >= 0 && c != '<'.code) c = r.read()
                if (c < 0) break
                // A tag ends at the first ">" outside quotes.
                tag.setLength(0)
                var quote = 0
                while (true) {
                    c = r.read()
                    if (c < 0 || (quote == 0 && c == '>'.code)) break
                    if (quote != 0) {
                        if (c == quote) quote = 0
                    } else if (
                        (c == '"'.code || c == '\''.code) &&
                            tag.length > 1 &&
                            (tag.startsWith("Record ") || tag.startsWith("Workout "))
                    )
                        quote = c
                    if (tag.length < 6000) tag.append(c.toChar())
                }
                if (tag.startsWith("Record ")) {
                    seen++
                    record(parts(tag))
                } else if (tag.startsWith("Workout ")) workout(parts(tag))
            }
            for ((t, a) in upper) lower[t]?.let { g.spot(from, "PRESSURE", Instant.ofEpochMilli(t), a, it) }
            if (seen == 0L) g.why = NOTHING
        }

        private fun parts(tag: CharSequence): Map<String, String> {
            val out = HashMap<String, String>()
            var i = tag.indexOf(" ")
            while (i in 0 until tag.length) {
                val eq = tag.indexOf("=", i)
                if (eq < 0 || eq + 1 >= tag.length) break
                val q = tag[eq + 1]
                val end = tag.indexOf(q.toString(), eq + 2)
                if (end < 0) break
                out[tag.substring(i, eq).trim()] = tag.substring(eq + 2, end)
                i = end + 1
            }
            return out
        }

        private fun record(p: Map<String, String>) {
            val type = p["type"]?.removePrefix("HKQuantityTypeIdentifier") ?: return
            if (type !in wanted) return
            val a = time(p["startDate"]) ?: return
            val who = Gather.Who(0, p["sourceName"].orEmpty())
            val unit = p["unit"].orEmpty()
            if (type == SLEEP) {
                val b = time(p["endDate"]) ?: return
                val v = p["value"].orEmpty().removePrefix("HKCategoryValueSleepAnalysis")
                val stage =
                    when (v) {
                        "AsleepDeep" -> Sums.DEEP
                        "AsleepCore" -> Sums.LIGHT
                        "AsleepREM" -> Sums.REM
                        "Awake" -> Sums.AWAKE
                        else -> 0
                    }
                if (v == "InBed") g.sleep(from, Session(a, b, emptyList(), who.name), bed = true)
                else
                    g.stretch(
                        from,
                        Session(a, b, if (stage == 0) emptyList() else listOf(Stage(stage, a, b)), who.name),
                    )
                return
            }
            val v = p["value"]?.toDoubleOrNull() ?: return
            when (type) {
                "StepCount" -> g.add(from, "STEPS", day(a), who, v)
                "DistanceWalkingRunning" ->
                    g.add(
                        from,
                        "METRES",
                        day(a),
                        who,
                        when (unit) {
                            "km" -> v * 1000
                            "mi" -> v * 1609.344
                            "m" -> v
                            else -> 0.0
                        },
                    )
                "ActiveEnergyBurned" -> g.add(from, "CALORIES", day(a), who, if (unit == "kJ") v / 4.184 else v)
                "HeartRate" -> g.beat(from, day(a), v)
                "RestingHeartRate" -> if (v in 25.0..150.0) g.whole(from, "RESTING", day(a), who, v)
                "OxygenSaturation" -> g.spot(from, "OXYGEN", a, if (v <= 1) v * 100 else v)
                "BodyMass" ->
                    g.spot(
                        from,
                        "WEIGHT",
                        a,
                        when (unit) {
                            "kg" -> v
                            "lb" -> v / 2.2046226
                            "st" -> v * 14 / 2.2046226
                            "g" -> v / 1000
                            else -> 0.0
                        },
                    )
                "BloodGlucose" -> g.spot(from, "SUGAR", a, if (unit.startsWith("mg")) v / 18.016 else v)
                "DietaryWater" ->
                    g.add(
                        from,
                        "WATER",
                        day(a),
                        who,
                        when (unit) {
                            "L" -> v * 1000
                            "fl_oz_us" -> v * 29.5735
                            "fl_oz_imp" -> v * 28.4131
                            "mL" -> v
                            else -> 0.0
                        },
                    )
                "VO2Max" -> g.spot(from, "FITNESS", a, v)
                "BloodPressureSystolic" -> upper[a.toEpochMilli()] = v
                "BloodPressureDiastolic" -> lower[a.toEpochMilli()] = v
            }
        }

        private fun workout(p: Map<String, String>) {
            val a = time(p["startDate"]) ?: return
            val b = time(p["endDate"])
            val min =
                p["duration"]?.toDoubleOrNull()?.let {
                    when (p["durationUnit"]) {
                        "min" -> it
                        "s",
                        "sec" -> it / 60
                        "hr" -> it * 60
                        else -> null
                    }
                } ?: b?.let { (it.epochSecond - a.epochSecond) / 60.0 } ?: return
            if (min in 0.5..1440.0) g.add(from, "EXERCISE", day(a), Gather.Who(0, p["sourceName"].orEmpty()), min)
        }

        companion object {
            const val SLEEP = "HKCategoryTypeIdentifierSleepAnalysis"
            // Apple's heart rate variability is worked out another way from Health Connect's, so the two can't share a
            // line: left out.
            val wanted =
                setOf(
                    SLEEP,
                    "StepCount",
                    "DistanceWalkingRunning",
                    "ActiveEnergyBurned",
                    "HeartRate",
                    "RestingHeartRate",
                    "OxygenSaturation",
                    "BodyMass",
                    "BloodGlucose",
                    "DietaryWater",
                    "VO2Max",
                    "BloodPressureSystolic",
                    "BloodPressureDiastolic",
                )
        }
    }
}
