// v2026.12.27.2
package art.kquinn.kuetv

import android.content.Context
import com.google.gson.Gson
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.util.concurrent.FutureTask
import java.util.zip.Deflater
import java.util.zip.DeflaterOutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.Inflater
import java.util.zip.InflaterInputStream
import kotlin.concurrent.thread

/**
 * The channels, films and series the provider last sent, kept on this TV or phone, so the app opens on them at once and
 * doesn't wait for the provider to send them all again. They are fetched afresh in the background when the kept ones
 * are more than a few hours old, and whenever the user reloads.
 *
 * They are packed ([Packer]), not kept as text: a provider's list can hold over a hundred thousand films and channels,
 * and a TV took so long to read those as text that KueTV sat on its loading page. And they are locked ([Safe]): every
 * address in them has the sign-in in it.
 */
object LibraryCache {
    /** Kept lists older than this are fetched again in the background when the app opens. */
    const val FRESH_MS = 6L * 60 * 60 * 1000

    /** How the lists were kept before they were packed: still read, once, after the update that packed them. */
    private class Kept(
        val who: String = "",
        val at: Long = 0,
        val ahead: Int = 0,
        /** The layout of what was kept. Older lists than the last one are fetched again. */
        val v: Int = 0,
        val liveCategories: List<Category>? = null,
        val channels: List<Channel>? = null,
        val filmCategories: List<Category>? = null,
        val films: List<Film>? = null,
        val showCategories: List<Category>? = null,
        val shows: List<Show>? = null,
    )

    /** The lists read back, and when they were fetched from the provider. */
    class Read(val library: Library, val at: Long)

    fun file(context: Context) = File(context.filesDir, "library$PACKED")

    /** Where another provider's lists are kept, for showing them alongside the one in use. */
    fun file(context: Context, account: Account) = File(context.filesDir, "library-" + who(account) + PACKED)

    /** Where the same lists were kept as text. */
    internal fun asText(file: File) = File(file.path.removeSuffix(PACKED) + ".json.gz")

    /** Says whose lists they are, so another account's are never shown. */
    fun who(account: Account): String =
        Integer.toHexString(
            (account.server + "\n" + account.user + "\n" + account.pass + "\n" + account.playlist).hashCode()
        )

    /** One at a time: two writing the same lists together left no file, and the next opening took half a minute. */
    @Synchronized
    fun write(file: File, account: Account, library: Library, at: Long = System.currentTimeMillis()) {
        val part = File(file.path + ".part")
        // Barely squeezed: it is read back far more often than it is written, and the packing has done most of it.
        val quick = Deflater(Deflater.BEST_SPEED)
        DeflaterOutputStream(Safe.into(part.outputStream()), quick, 64 * 1024).use { out ->
            Packer(out).apply {
                number(MARK)
                text(0, who(account))
                number(at)
                number(library.serverAheadSec.toLong())
                categories(library.liveCategories)
                number(library.channels.size.toLong())
                for (c in library.channels) {
                    text(1, c.id)
                    text(2, c.name)
                    text(3, c.logo)
                    text(4, c.categoryId)
                    text(5, c.url)
                    number(c.catchupDays.toLong())
                    text(6, c.drm)
                    text(7, c.country)
                }
                categories(library.filmCategories)
                number(library.films.size.toLong())
                for (f in library.films) {
                    text(1, f.id)
                    text(2, f.name)
                    text(3, f.poster)
                    text(4, f.categoryId)
                    text(5, f.url)
                    number(f.added)
                    number(f.rating.toRawBits().toLong())
                    number(f.year.toLong())
                }
                categories(library.showCategories)
                number(library.shows.size.toLong())
                for (s in library.shows) {
                    text(1, s.id)
                    text(2, s.name)
                    text(3, s.poster)
                    text(4, s.categoryId)
                    number(s.added)
                    text(8, s.about.plot)
                    text(9, s.about.genre)
                    text(10, s.about.year)
                    text(11, s.about.rating)
                    number(s.about.minutes.toLong())
                    text(12, s.about.trailer)
                    text(13, s.about.backdrop)
                }
                number(MARK)
                finish()
            }
        }
        quick.end()
        // Put in the old one's place in one step, so there is always a whole one to open on.
        if (part.renameTo(file)) asText(file).delete()
        else Report.note("Provider", "couldn't keep the lists on this device")
    }

    /** The kept lists, if there are any and they are [account]'s; null otherwise, or when the file can't be read. */
    fun read(file: File, account: Account): Read? {
        if (file.exists()) {
            val read = runCatching { packed(file, account) }.getOrNull() ?: return null
            if (Safe.locks && !Safe.isLocked(file)) again(file, account, read)
            return read
        }
        val old = asText(file).takeIf { it.exists() } ?: return null
        val read = runCatching { text(old, account) }.getOrNull() ?: return null
        again(file, account, read)
        return read
    }

    /** Kept the way they are now for next time, out of the way of the screen. */
    private fun again(file: File, account: Account, read: Read) {
        val was = file.lastModified()
        thread(name = "KueTV packing", priority = Thread.MIN_PRIORITY) {
            runCatching { if (file.lastModified() == was) write(file, account, read.library, read.at) }
        }
    }

    /** The lists being read since before there was a screen, and whose. */
    private var early: Pair<Account, FutureTask<Read?>>? = null
    /** Its own lock: the screen must never wait for lists being written. */
    private val earlyLock = Any()

    /** Starts reading the lists as KueTV opens, while its screen is still being put together. */
    fun readEarly(context: Context) {
        val app = context.applicationContext
        val account = AccountStore.load(app)
        val task = FutureTask { read(file(app), account) }
        synchronized(earlyLock) {
            if (!account.isSet || early != null) return
            early = account to task
        }
        thread(name = "KueTV lists") { task.run() }
    }

    /** What [readEarly] read for [account], once; else read now. */
    fun readOnce(context: Context, account: Account): Read? {
        val task = synchronized(earlyLock) { early.also { early = null } }
        return if (task?.first == account) runCatching { task.second.get() }.getOrNull()
        else read(file(context), account)
    }

    private fun packed(file: File, account: Account): Read? =
        InflaterInputStream(Safe.from(file), Inflater(), 64 * 1024).use { from ->
            val p = Unpacker(from)
            if (p.number() != MARK || p.text(0) != who(account)) return null
            val at = p.number()
            val ahead = p.number().toInt()
            val liveCategories = p.categories()
            val channels = p.list {
                Channel(
                    id = p.words(1),
                    name = p.words(2),
                    logo = p.words(3),
                    categoryId = p.words(4),
                    url = p.words(5),
                    catchupDays = p.number().toInt(),
                    drm = p.text(6),
                    country = p.text(7),
                )
            }
            val filmCategories = p.categories()
            val films = p.list {
                Film(
                    id = p.words(1),
                    name = p.words(2),
                    poster = p.words(3),
                    categoryId = p.words(4),
                    url = p.words(5),
                    added = p.number(),
                    rating = Float.fromBits(p.number().toInt()),
                    year = p.number().toInt(),
                )
            }
            val showCategories = p.categories()
            val shows = p.list {
                val id = p.words(1)
                val name = p.words(2)
                val poster = p.words(3)
                val categoryId = p.words(4)
                val added = p.number()
                val about =
                    About(
                        plot = p.words(8),
                        genre = p.words(9),
                        year = p.words(10),
                        rating = p.words(11),
                        minutes = p.number().toInt(),
                        trailer = p.text(12),
                        backdrop = p.words(13),
                    )
                Show(id, name, poster, categoryId, about, added)
            }
            // The whole of it was there.
            if (p.number() != MARK || (channels.isEmpty() && films.isEmpty())) return null
            Read(
                Library(
                    liveCategories,
                    channels,
                    filmCategories,
                    films,
                    showCategories,
                    shows,
                    // A playlist link has no login to ask the guide or catch-up with.
                    account.takeIf { it.isLogin },
                    ahead,
                ),
                at,
            )
        }

    private fun text(file: File, account: Account): Read? {
        val kept =
            InputStreamReader(GZIPInputStream(file.inputStream()), Charsets.UTF_8).use {
                Gson().fromJson(it, Kept::class.java)
            } ?: return null
        if (kept.who != who(account)) return null
        val channels = kept.channels ?: return null
        val films = kept.films ?: return null
        if (channels.isEmpty() && films.isEmpty()) return null
        return Read(
            Library(
                kept.liveCategories.orEmpty(),
                channels,
                kept.filmCategories.orEmpty(),
                films,
                kept.showCategories.orEmpty(),
                kept.shows.orEmpty(),
                account.takeIf { it.isLogin },
                kept.ahead,
            ),
            // Kept before films had ratings: shown at once, but fetched again in the background straight away.
            if (kept.v < LAST_TEXT) 0L else kept.at,
        )
    }

    private const val PACKED = ".kept"
    /** The last layout kept as text. */
    private const val LAST_TEXT = 3
    /** At the start and the end of the packed lists. Its last figure is their layout: a new one when that changes. */
    private const val MARK = 0x4B7565_04L

    /** Whether two sets of lists hold the same channels, films and series. */
    fun same(a: Library, b: Library): Boolean =
        a.serverAheadSec == b.serverAheadSec &&
            a.channels == b.channels &&
            a.films == b.films &&
            a.shows == b.shows &&
            a.liveCategories == b.liveCategories &&
            a.filmCategories == b.filmCategories &&
            a.showCategories == b.showCategories
}

/**
 * Writes texts and numbers small and quick to read back. Each kind of text has a slot, and only where one stops being
 * like the last in its slot is written: thousands of addresses in a row differ only in their number.
 */
internal class Packer(private val out: OutputStream) {
    private val buffer = ByteArray(64 * 1024)
    private var used = 0
    private val last = Array(SLOTS) { ByteArray(0) }

    fun number(value: Long) {
        // Small ones, minus or plus, in a byte or two.
        var v = (value shl 1) xor (value shr 63)
        while (v and 0x7FL.inv() != 0L) {
            byte((v.toInt() and 0x7F) or 0x80)
            v = v ushr 7
        }
        byte(v.toInt())
    }

    fun text(slot: Int, value: String?) {
        if (value == null) {
            number(0)
            return
        }
        val now = value.toByteArray(Charsets.UTF_8)
        val before = last[slot]
        val most = minOf(now.size, before.size)
        var alike = 0
        while (alike < most && now[alike] == before[alike]) alike++
        number(alike + 1L)
        number((now.size - alike).toLong())
        for (i in alike until now.size) byte(now[i].toInt())
        last[slot] = now
    }

    fun categories(list: List<Category>) {
        number(list.size.toLong())
        for (c in list) {
            text(4, c.id)
            text(2, c.name)
        }
    }

    fun finish() {
        out.write(buffer, 0, used)
        used = 0
    }

    private fun byte(b: Int) {
        if (used == buffer.size) finish()
        buffer[used++] = b.toByte()
    }

    companion object {
        const val SLOTS = 16
    }
}

/** Reads back what a [Packer] wrote, asked for in the same order. */
internal class Unpacker(private val from: InputStream) {
    private val buffer = ByteArray(64 * 1024)
    private var at = 0
    private var end = 0
    private val texts = Array(Packer.SLOTS) { ByteArray(256) }
    private val long = IntArray(Packer.SLOTS)
    private val said = arrayOfNulls<String>(Packer.SLOTS)

    private fun fill() {
        end = from.read(buffer)
        at = 0
        if (end <= 0) throw EOFException()
    }

    fun number(): Long {
        var v = 0L
        var shift = 0
        while (true) {
            if (at == end) fill()
            val b = buffer[at++].toInt()
            v = v or ((b and 0x7F).toLong() shl shift)
            if (b >= 0) break
            shift += 7
            if (shift > 63) throw IOException("not a number")
        }
        return (v ushr 1) xor -(v and 1)
    }

    fun text(slot: Int): String? {
        val alike = number().toInt() - 1
        if (alike < 0) return null
        val more = number().toInt()
        if (alike > long[slot] || more !in 0..LONGEST) throw IOException("not a text")
        // The same again: the same text, not another copy of it.
        if (more == 0 && alike == long[slot])
            said[slot]?.let {
                return it
            }
        val size = alike + more
        if (size > texts[slot].size) texts[slot] = texts[slot].copyOf(maxOf(size, texts[slot].size * 2))
        val into = texts[slot]
        var done = alike
        while (done < size) {
            if (at == end) fill()
            val n = minOf(size - done, end - at)
            System.arraycopy(buffer, at, into, done, n)
            at += n
            done += n
        }
        long[slot] = size
        return (if (size == 0) "" else String(into, 0, size, Charsets.UTF_8)).also { said[slot] = it }
    }

    fun words(slot: Int): String = text(slot).orEmpty()

    fun <T> list(one: () -> T): List<T> {
        val size = number().toInt()
        if (size !in 0..MOST) throw IOException("not a list")
        return ArrayList<T>(size).apply { repeat(size) { add(one()) } }
    }

    fun categories(): List<Category> = list { Category(words(4), words(2)) }

    private companion object {
        const val LONGEST = 1 shl 20
        const val MOST = 5_000_000
    }
}
