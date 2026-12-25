// v2026.12.25
package com.tom_roush.pdfbox.text

import com.tom_roush.pdfbox.pdmodel.PDDocument

/** The words of a PDF's pages, first to last. */
class PDFTextStripper {
    var startPage = 1
    var endPage = Int.MAX_VALUE

    fun getText(doc: PDDocument): String =
        (startPage..minOf(endPage, doc.numberOfPages)).joinToString("\n") {
            doc.pdf.pageAtIndex((it - 1).toULong())?.string.orEmpty()
        }
}
