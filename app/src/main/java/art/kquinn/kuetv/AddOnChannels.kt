// v2026.12.24
package art.kquinn.kuetv

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Request

/**
 * An add-on's TV channels tested one by one, then kept all, in part or not at all. A channel left out is kept out of
 * Live TV on this device only; the add-on itself stays until it is removed.
 */
object AddOnChannels {
    /** Goes up when a channel is left out or let back in, so Live TV reads the add-ons' channels again. */
    var changes by mutableIntStateOf(0)

    private fun prefs(context: Context) = context.getSharedPreferences("addon-channels", Context.MODE_PRIVATE)

    /** Every channel left out, written "<add-on base>|<the add-on's id for the channel>". */
    fun hidden(context: Context): Set<String> = prefs(context).getStringSet("hidden", emptySet()).orEmpty()

    fun key(base: String, itemId: String) = "$base|$itemId"

    /** Leaves [keys] out of Live TV ([out] true), or lets them back in. */
    fun setOut(context: Context, keys: Collection<String>, out: Boolean) {
        val now = hidden(context).toMutableSet()
        if (out) now.addAll(keys) else now.removeAll(keys.toSet())
        prefs(context).edit().putStringSet("hidden", now).apply()
        changes++
        Report.note("Add-ons", (if (out) "left out " else "let back in ") + keys.size + " TV channel(s)")
    }

    /**
     * One channel and how its test went: [works] true plays, false doesn't, null couldn't be tested here (a torrent).
     */
    class Result(val name: String, val key: String, val works: Boolean?, val why: String)

    /**
     * The add-on's TV channels, all of them, left-out ones too (so they can be let back in). Call off the main thread.
     */
    fun channelsOf(addOn: AddOn) = AddOns.tvChannels(listOf(addOn))

    /** The add-on's id for a channel, from the address Live TV keeps for it. */
    fun itemId(channel: Channel): String = channel.url.removePrefix(AddOns.TV).substringAfter('|')

    /**
     * Tests every channel: asks the add-on for the channel's streams, then opens the first web one and reads its start.
     * Six at a time; [onEach] is told how many are done.
     */
    suspend fun test(addOn: AddOn, channels: List<Channel>, onEach: (Int) -> Unit): List<Result> =
        withContext(Dispatchers.IO) {
            val gate = Semaphore(6)
            val done = AtomicInteger(0)
            coroutineScope {
                channels
                    .map { ch ->
                        async {
                            gate.withPermit {
                                val r = runCatching {
                                    one(addOn, ch)
                                }
                                    .getOrElse {
                                        Result(
                                            ch.name,
                                            key(addOn.base, itemId(ch)),
                                            false,
                                            "test failed: " + it.javaClass.simpleName,
                                        )
                                    }
                                onEach(done.incrementAndGet())
                                r
                            }
                        }
                    }
                    .awaitAll()
            }
                .also { all ->
                    Report.note(
                        "Add-ons",
                        addOn.name +
                            ": tested " +
                            all.size +
                            " TV channels: " +
                            all.count { it.works == true } +
                            " play, " +
                            all.count { it.works == false } +
                            " don't, " +
                            all.count { it.works == null } +
                            " not testable here",
                    )
                }
        }

    private val http by lazy { Provider.http.newBuilder().callTimeout(10, TimeUnit.SECONDS).build() }

    private fun one(addOn: AddOn, ch: Channel): Result {
        val id = itemId(ch)
        val k = key(addOn.base, id)
        val streams = AddOns.streamsFor(listOf(addOn), "tv", ch.name, knownId = id).streams
        if (streams.isEmpty()) return Result(ch.name, k, false, "the add-on gives no stream")
        val web =
            streams.firstOrNull { it.url.startsWith("http") }
                ?: return Result(ch.name, k, null, "a torrent: not tested here")
        val req =
            Request.Builder()
                .url(web.url)
                .header("Range", "bytes=0-4095")
                .apply { web.headers.forEach { (h, v) -> header(h, v) } }
                .build()
        http.newCall(req).execute().use { res ->
            if (res.code !in 200..299) return Result(ch.name, k, false, "the stream answered " + res.code)
            val start =
                res.body
                    .byteStream()
                    .let { s ->
                        ByteArray(4096).let { b ->
                            val n = s.read(b)
                            if (n <= 0) "" else String(b, 0, n, Charsets.ISO_8859_1)
                        }
                    }
                    .orEmpty()
            if (start.isEmpty()) return Result(ch.name, k, false, "the stream sent nothing")
            // A playlist that lists nothing to play is as good as none.
            if (start.startsWith("#EXTM3U") && !start.contains("#EXTINF") && !start.contains("#EXT-X-STREAM-INF"))
                return Result(ch.name, k, false, "an empty playlist")
            return Result(ch.name, k, true, "plays")
        }
    }
}
