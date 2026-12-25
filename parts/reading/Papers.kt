// v2026.12.25
package com.tom_roush.pdfbox.pdmodel

import java.io.Closeable
import java.io.File
import java.io.IOException
import kue.base.inputStream
import platform.Foundation.NSURL
import platform.PDFKit.PDFDocument

/** A PDF, opened to read its words. */
class PDDocument private constructor(internal val pdf: PDFDocument) : Closeable {
    val numberOfPages: Int
        get() = pdf.pageCount.toInt()

    override fun close() {}

    companion object {
        fun load(file: File): PDDocument {
            // The iPhone gives nothing at all for a file that isn't a PDF, so its first letters are looked at first.
            val start =
                file.inputStream().use { s -> ByteArray(1024).let { b -> b.decodeToString(0, maxOf(s.read(b), 0)) } }
            if ("%PDF-" !in start) throw IOException("not a PDF")
            return PDDocument(PDFDocument(NSURL.fileURLWithPath(file.path)))
        }
    }
}
