// v2026.12.30
package art.kquinn.kuemoney

import android.app.Activity
import android.os.Bundle
import com.google.gson.Gson
import java.io.File
import java.time.LocalDate
import kotlin.concurrent.thread

/** Only in the trial's own build: writes what KueMoney holds, or what it reads in the PDFs put in its folder, to a file. */
class CheckActivity : Activity() {
    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val what = intent.getStringExtra("do").orEmpty()
        val c = applicationContext
        Report.init(c)
        Books.init(c)
        Money.init(c)
        thread {
            val said = runCatching { if (what == "pdf") pdfs() else books() }.getOrElse { mapOf<String, Any?>("error" to it.stackTraceToString().take(2000)) }
            File(filesDir, "$what.tmp").writeText(Gson().toJson(said))
            File(filesDir, "$what.tmp").renameTo(File(filesDir, "$what.json"))
        }
        finish()
    }

    private fun books(): Any =
        mapOf(
            "allowed" to NoticeListener.allowed(this),
            "area" to Books.area.code,
            "sign" to Sums.sign,
            "here" to Banks.onPhone(this, Books.area).map { it.name },
            "pdf" to PdfWords.can(),
            "txns" to Books.txns.toList(),
            "waiting" to Books.waiting.toList(),
            "debts" to Books.debts.toList(),
            "choices" to Books.choices,
        )

    private fun pdfs(): Any =
        File(filesDir, "pdf").listFiles().orEmpty().sortedBy { it.name }.associate { f ->
            val start = System.nanoTime()
            f.name to
                runCatching {
                    val pages = PdfWords.read(this, f.readBytes(), if (f.name.startsWith("locked")) "York1" else "")
                    val read = System.nanoTime()
                    val s = Statements.read(pages, LocalDate.of(2026, 12, 30), f.name.contains("-USD-"))
                    mapOf<String, Any?>(
                        "pages" to pages.size,
                        "words" to pages.sumOf { it.size },
                        "all" to pages.takeIf { f.name.substringBefore("-") in listOf("axis", "desjardins", "fidelity", "icici", "kbc", "n26", "scotiabank", "ubs", "wells") },
                        "ms" to (read - start) / 1_000_000,
                        "readMs" to (System.nanoTime() - read) / 1_000_000,
                        "adds" to s.adds,
                        "proved" to s.proved,
                        "txns" to s.txns.map { it.day + "|" + it.pence },
                    )
                }
                    .getOrElse { mapOf<String, Any?>("error" to it.toString().take(300), "ms" to (System.nanoTime() - start) / 1_000_000) }
        }
}
