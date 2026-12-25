// v2026.12.25
package org.xmlpull.v1

import android.text.Html
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.io.Reader

class XmlPullParserException(message: String) : IOException(message)

/** XML read one tag at a time. Small slips in a file, such as an unknown sign, are passed over. */
class XmlPullParser {
    private class Tag(val name: String, val pairs: List<Pair<String, String>>)

    private var from: Reader? = null
    private val room = CharArray(16 * 1024)
    private var at = 0
    private var end = 0
    private var held = -2
    private val open = ArrayList<String>()
    private var tag: Tag? = null
    private var shut: String? = null
    private var said: String? = null

    var eventType: Int = START_DOCUMENT
        private set

    val depth: Int
        get() = open.size

    val lineNumber: Int
        get() = 0

    fun setFeature(name: String, on: Boolean) {}

    fun setInput(from: Reader?) {
        this.from = from
        eventType = START_DOCUMENT
    }

    fun setInput(from: InputStream, encoding: String?) = setInput(InputStreamReader(from, encoding ?: "UTF-8"))

    private fun take(): Int {
        if (held != -2) return held.also { held = -2 }
        if (at >= end) {
            end = maxOf(from?.read(room, 0, room.size) ?: -1, 0)
            at = 0
            if (end == 0) return -1
        }
        return room[at++].code
    }

    private fun look(): Int = take().also { held = it }

    val name: String
        get() = (if (eventType == START_TAG) tag?.name else if (eventType == END_TAG) shut else null).orEmpty()

    val namespace: String
        get() = ""

    val prefix: String?
        get() = name.substringBefore(':', "").ifEmpty { null }

    val text: String
        get() = if (eventType == TEXT) said.orEmpty() else ""

    val isWhitespace: Boolean
        get() = said.isNullOrBlank()

    val attributeCount: Int
        get() = if (eventType == START_TAG) tag?.pairs?.size ?: 0 else -1

    fun getAttributeName(i: Int): String = tag!!.pairs[i].first

    fun getAttributeValue(i: Int): String = tag!!.pairs[i].second

    fun getAttributeValue(space: String?, name: String): String? =
        tag?.pairs?.firstOrNull { it.first == name || it.first.substringAfter(':') == name && ':' !in name }?.second

    /** A tag that shuts itself has its end told next. */
    private var ends: String? = null

    fun next(): Int {
        ends?.let {
            ends = null
            shut = it
            open.removeLastOrNull()
            eventType = END_TAG
            return END_TAG
        }
        val words = StringBuilder()
        while (true) {
            val c = look()
            if (c < 0) {
                if (words.isNotBlank() && open.isNotEmpty()) return told(words)
                eventType = END_DOCUMENT
                return END_DOCUMENT
            }
            if (c != '<'.code) {
                words.append(take().toChar())
                continue
            }
            if (words.isNotEmpty() && open.isNotEmpty()) return told(words)
            words.clear()
            take()
            when (look().toChar()) {
                '!' -> {
                    take()
                    val start = StringBuilder()
                    repeat(2) {
                        if (look() >= 0 && (look().toChar() == '-' || look().toChar() == '['))
                            start.append(take().toChar())
                    }
                    if (start.startsWith("--")) until("-->")
                    else if (start.startsWith("[")) {
                        until("[")
                        said = until("]]>")
                        eventType = TEXT
                        if (open.isNotEmpty()) return TEXT
                    } else kind()
                }
                '?' -> until("?>")
                '/' -> {
                    take()
                    val n = until(">").trim()
                    // What was left open inside is shut with it.
                    val i = open.lastIndexOf(n)
                    if (i < 0) continue
                    while (open.size > i) open.removeAt(open.size - 1)
                    shut = n
                    eventType = END_TAG
                    return END_TAG
                }
                else -> {
                    tag = start()
                    open += tag!!.name
                    eventType = START_TAG
                    return START_TAG
                }
            }
        }
    }

    private fun told(words: StringBuilder): Int {
        said = plain(words.toString())
        eventType = TEXT
        return TEXT
    }

    fun nextTag(): Int {
        do next() while (eventType == TEXT && said.isNullOrBlank())
        if (eventType != START_TAG && eventType != END_TAG) throw XmlPullParserException("expected a tag")
        return eventType
    }

    fun nextText(): String {
        val out = StringBuilder()
        while (next() == TEXT) out.append(said)
        if (eventType != END_TAG) throw XmlPullParserException("expected text")
        return out.toString()
    }

    fun nextToken(): Int = next()

    private fun until(mark: String): String {
        val out = StringBuilder()
        while (true) {
            val c = take()
            if (c < 0) return out.toString()
            out.append(c.toChar())
            if (c.toChar() == mark.last() && out.endsWith(mark)) return out.substring(0, out.length - mark.length)
        }
    }

    /** A document's own rules, with their brackets inside brackets. */
    private fun kind() {
        var deep = 0
        while (true) {
            val c = take()
            if (c < 0) return
            if (c == '['.code) deep++ else if (c == ']'.code) deep-- else if (c == '>'.code && deep <= 0) return
        }
    }

    private fun gap() {
        while (look() >= 0 && look().toChar().isWhitespace()) take()
    }

    private fun start(): Tag {
        fun word(): String {
            val out = StringBuilder()
            while (look() >= 0 && !look().toChar().isWhitespace() && look().toChar() !in "=/>") out.append(
                take().toChar()
            )
            return out.toString()
        }
        val name = word()
        val pairs = ArrayList<Pair<String, String>>()
        while (true) {
            gap()
            val c = look()
            if (c < 0) break
            if (c == '>'.code) {
                take()
                break
            }
            if (c == '/'.code) {
                take()
                if (look() == '>'.code) {
                    take()
                    ends = name
                    break
                }
                continue
            }
            val key = word()
            gap()
            if (look() != '='.code) {
                if (key.isEmpty()) take() else pairs += key to ""
                continue
            }
            take()
            gap()
            val quote = look()
            val value =
                if (quote == '"'.code || quote == '\''.code) {
                    take()
                    until(quote.toChar().toString())
                } else word()
            pairs += key to plain(value)
        }
        return Tag(name, pairs)
    }

    private fun plain(text: String): String = if ('&' in text) Html.signs(text) else text

    companion object {
        const val START_DOCUMENT = 0
        const val END_DOCUMENT = 1
        const val START_TAG = 2
        const val END_TAG = 3
        const val TEXT = 4
        const val FEATURE_PROCESS_NAMESPACES = "http://xmlpull.org/v1/doc/features.html#process-namespaces"
    }
}

class XmlPullParserFactory private constructor() {
    var isNamespaceAware = false

    fun newPullParser(): XmlPullParser = XmlPullParser()

    companion object {
        fun newInstance(): XmlPullParserFactory = XmlPullParserFactory()
    }
}
