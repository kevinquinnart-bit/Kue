// v2026.12.29
package art.kquinn.kuesounds

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.os.Process
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The audiobooks, for KueBooks to show on its shelf: `audiobooks` lists them and `cover/<id>` is the cover of one.
 * Nothing can be changed through it, and they are played here ([LISTEN]). Answers only the Kue apps: signed with this
 * app's key, or with the one KueBooks is signed with ([KUE_KEY]).
 */
class BookShelfProvider : ContentProvider() {
    override fun onCreate() = true

    private fun allowed(): Boolean {
        val pm = context?.packageManager ?: return false
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return true
        if (pm.checkSignatures(uid, Process.myUid()) == PackageManager.SIGNATURE_MATCH) return true
        return pm.getPackagesForUid(uid).orEmpty().any { p ->
            runCatching {
                    @Suppress("DEPRECATION")
                    val certs =
                        if (Build.VERSION.SDK_INT >= 28)
                            pm.getPackageInfo(p, PackageManager.GET_SIGNING_CERTIFICATES)
                                .signingInfo
                                ?.apkContentsSigners
                        else pm.getPackageInfo(p, PackageManager.GET_SIGNATURES).signatures
                    certs.orEmpty().any { sha256(it.toByteArray()) == KUE_KEY }
                }
                .getOrDefault(false)
        }
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        if (!allowed()) throw SecurityException("Kue apps only")
        val out = MatrixCursor(COLUMNS)
        if (uri.pathSegments.firstOrNull() != LIST) return out
        ready()
        for (b in Books.books) {
            if (!b.audio || b.parts.isEmpty()) continue
            val left = Books.place(b.id)
            // A cover kept here is asked for by itself; its mark changes when it does.
            val cover =
                when (val c = Books.coverOf(b)) {
                    is File -> "here " + c.name + " " + c.lastModified()
                    is String -> c
                    else -> ""
                }
            out.addRow(
                arrayOf<Any>(b.id, b.title, b.author, cover, Books.progress(b), left.at, if (left.done) 1 else 0)
            )
        }
        return out
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (!allowed()) throw SecurityException("Kue apps only")
        if (mode != "r" || uri.pathSegments.firstOrNull() != COVER) throw FileNotFoundException()
        ready()
        val cover = uri.pathSegments.getOrNull(1)?.let { Books.get(it) }?.let { Books.coverOf(it) }
        return ParcelFileDescriptor.open(
            cover as? File ?: throw FileNotFoundException(),
            ParcelFileDescriptor.MODE_READ_ONLY,
        )
    }

    /** The books and where each was left, read from the phone when the app isn't open. */
    private fun ready() {
        val app = requireNotNull(context).applicationContext
        val done = CountDownLatch(1)
        val read = Runnable {
            try {
                Sync.look(app)
                Books.init(app)
            } finally {
                done.countDown()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) read.run() else Handler(Looper.getMainLooper()).post(read)
        // An empty list would say that there are no audiobooks.
        check(done.await(WAIT, TimeUnit.SECONDS)) { "busy" }
    }

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0

    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

    companion object {
        /** What KueBooks opens this app with to play a book, and the book's id with it. */
        const val LISTEN = "art.kquinn.kuesounds.LISTEN"
        const val BOOK = "book"

        private const val LIST = "audiobooks"
        private const val COVER = "cover"
        private val COLUMNS = arrayOf("id", "title", "author", "cover", "heard", "at", "done")
        private const val WAIT = 10L

        /** The SHA-256 of the certificate KueBooks and most Kue apps are signed with. */
        const val KUE_KEY = "f0b58ba031fa9f472359483a560aab31fa44f6756f000c4b848207ab1b118f5b"

        private fun sha256(b: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }
    }
}
