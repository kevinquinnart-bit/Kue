// v2026.12.24
package art.kquinn.kuebooks

import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * What KueBooks shows on KuePhone's home screen (see [KuePanelProvider]): "Carry on reading", the books being read,
 * newest first, with how far through; a tap opens the book where it was left.
 */
object KuePanels {
    fun list(context: Context): List<Pair<String, String>> = listOf("reading" to "Carry on reading")

    fun rows(context: Context, id: String): List<PanelRow> {
        if (id != "reading") return emptyList()
        if (!Shelf.ready())
            onMain {
                if (!Shelf.ready()) {
                    Report.init(context.applicationContext)
                    Shelf.init(context.applicationContext)
                }
            }
        val places = Shelf.places
        val reading =
            Rules.order(Shelf.books, places).filter {
                val p = places[it.id]
                p != null && p.at > 0 && !p.done
            }
        if (reading.isEmpty())
            return listOf(
                PanelRow("line", if (Shelf.books.isEmpty()) "No books yet" else "Nothing being read", "", "open:")
            )
        return reading.take(3).map { b ->
            PanelRow("line", b.title, Rules.progressWords(b.kind, Shelf.place(b.id)), "open:book:" + b.id)
        }
    }

    fun act(context: Context, action: String): String? = null

    /** Opened from KuePhone's panel: the book tapped there. */
    fun opened(intent: Intent?) {
        val where = intent?.getStringExtra(KuePanelProvider.OPEN) ?: return
        intent.removeExtra(KuePanelProvider.OPEN)
        if (where.startsWith("book:")) Ui.opening = where.removePrefix("book:")
    }

    private fun onMain(f: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            f()
            return
        }
        val done = CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            try {
                f()
            } finally {
                done.countDown()
            }
        }
        done.await(3, TimeUnit.SECONDS)
    }
}
