// v2026.12.25
package kue.parts

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.util.Size
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.IO
import kue.base.Phone
import kue.base.Res
import kue.base.nowMillis
import kue.base.readBytes
import kue.base.writeBytes
import okhttp3.OkHttpClient
import okhttp3.Request

/** Pictures from the phone, a file or the web, kept ready while there is room and the web's kept on the phone. */
object Pictures {
    /** The most kept ready, in thousandths of a million bytes. */
    var most = 96 * 1024
    private val ready by lazy {
        object : LruCache<String, Bitmap>(most) {
            override fun sizeOf(key: String, value: Bitmap): Int = value.width * value.height * 4 / 1024 + 1
        }
    }
    private val room by lazy { File(Phone.app.cacheDir, "pictures").apply { mkdirs() } }
    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    /** A few at a time, so a long list of pictures doesn't take all of the phone. */
    @OptIn(ExperimentalCoroutinesApi::class) val turn: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(4)

    fun name(of: Any, side: Int): String = "$of|$side"

    fun kept(of: Any, side: Int): Bitmap? = ready.get(name(of, side))

    fun clear() = ready.evictAll()

    fun forget() {
        clear()
        room.listFiles().orEmpty().forEach { it.delete() }
    }

    fun space(): Long = room.listFiles().orEmpty().sumOf { it.length() }

    /** The picture [of] something, no bigger than it needs to be to fill [side] dots. Call off the main thread. */
    fun read(of: Any, side: Int, heads: Map<String, String> = emptyMap()): Bitmap? {
        kept(of, side)?.let {
            return it
        }
        val got =
            when (of) {
                is Bitmap -> of
                is File -> file(of, side)
                is ByteArray -> small(of, side)
                is Int -> Res.raw(of).use { small(it.readBytes(), side) }
                is Uri -> uri(of, side, heads)
                else ->
                    uri(
                        if ("://" in of.toString()) Uri.parse(of.toString()) else Uri.fromFile(File(of.toString())),
                        side,
                        heads,
                    )
            }
        if (got != null && of !is Bitmap && of !is ByteArray) ready.put(name(of, side), got)
        return got
    }

    private fun file(f: File, side: Int): Bitmap? = if (f.isFile) small(f.readBytes(), side) else null

    /** Read at a half, a quarter and so on when it is much bigger than asked for. */
    private fun small(bytes: ByteArray, side: Int): Bitmap? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        if (size.outWidth <= 0) return null
        val how = BitmapFactory.Options()
        while (minOf(size.outWidth, size.outHeight) / (how.inSampleSize * 2) >= side) how.inSampleSize *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, how)
    }

    private fun uri(at: Uri, side: Int, heads: Map<String, String>): Bitmap? =
        when (at.scheme) {
            "http",
            "https" -> web(at.toString(), side, heads)
            "content" -> ContentResolver.phone.loadThumbnail(at, Size(side, side), null)
            else -> ContentResolver.phone.openInputStream(at)?.use { small(it.readBytes(), side) }
        }

    private fun web(address: String, side: Int, heads: Map<String, String>): Bitmap? {
        val f = File(room, address.hashCode().toUInt().toString(16) + "-" + address.length)
        if (f.isFile) {
            f.setLastModified(nowMillis())
            return file(f, side)
        }
        val asked = Request.Builder().url(address)
        for ((k, v) in heads) asked.header(k, v)
        val bytes =
            http.newCall(asked.build()).execute().use { r -> if (r.isSuccessful) r.body.bytes() else null }
                ?: return null
        val made = small(bytes, side) ?: return null
        f.writeBytes(bytes)
        tidy()
        return made
    }

    private var since = 0

    /** The oldest go once the kept ones pass 200 MB. */
    private fun tidy() {
        if (++since < 50) return
        since = 0
        val all = room.listFiles().orEmpty().sortedByDescending { it.lastModified() }
        var total = 0L
        for (f in all) {
            total += f.length()
            if (total > 200_000_000L) f.delete()
        }
    }
}

fun pictures() {}
