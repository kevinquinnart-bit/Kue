// v2026.12.30
package org.xml.sax

import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader
import java.io.SequenceInputStream
import java.nio.charset.Charset
import kue.base.Charsets

open class SAXException(message: String? = null) : Exception(message)

class InputSource(val characterStream: Reader) {
    /** Bytes, in the letters the file says it is written in at its start. */
    constructor(from: InputStream) : this(worded(from))
}

private val WRITTEN_IN = Regex("encoding\\s*=\\s*[\"']([A-Za-z0-9._-]+)")

private fun worded(from: InputStream): Reader {
    val start = ByteArray(256)
    var n = 0
    while (n < start.size) {
        val more = from.read(start, n, start.size - n)
        if (more <= 0) break
        n += more
    }
    val head = CharArray(n) { (start[it].toInt() and 255).toChar() }.concatToString()
    val kind = WRITTEN_IN.find(head.substringBefore("?>"))?.groupValues?.get(1)
    val letters = kind?.let { runCatching { Charset.forName(it) }.getOrNull() } ?: Charsets.UTF_8
    return InputStreamReader(SequenceInputStream(ByteArrayInputStream(start, 0, n), from), letters)
}

/** What a tag says of itself. */
class Attributes internal constructor(private val pairs: List<Pair<String, String>>) {
    val length: Int
        get() = pairs.size

    fun getQName(i: Int): String = pairs[i].first

    fun getLocalName(i: Int): String = pairs[i].first.substringAfter(':')

    fun getValue(i: Int): String = pairs[i].second

    fun getValue(name: String): String? = pairs.firstOrNull { it.first == name }?.second
}

fun interface EntityResolver {
    fun resolveEntity(name: String?, address: String?): InputSource?
}

interface ErrorHandler
