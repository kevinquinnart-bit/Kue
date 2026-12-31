// v2026.12.31
package javax.xml.parsers

import java.io.InputStream
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Words
import org.xml.sax.Attributes
import org.xml.sax.EntityResolver
import org.xml.sax.ErrorHandler
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import org.xmlpull.v1.XmlPullParser

class DocumentBuilderFactory private constructor() {
    var isNamespaceAware = false

    fun newDocumentBuilder(): DocumentBuilder = DocumentBuilder()

    companion object {
        fun newInstance(): DocumentBuilderFactory = DocumentBuilderFactory()
    }
}

/** Reads a whole XML file into memory. Nothing it points at outside itself is ever fetched. */
class DocumentBuilder internal constructor() {
    fun setEntityResolver(by: EntityResolver?) {}

    fun setErrorHandler(by: ErrorHandler?) {}

    fun parse(from: InputStream): Document {
        val x = XmlPullParser()
        x.setInput(from, null)
        val open = ArrayList<Element>()
        // What each short name before a colon stands for, as it is inside each element that is open.
        val spaces = ArrayList<Map<String, String>>()
        var root: Element? = null
        while (true) {
            when (x.next()) {
                XmlPullParser.START_TAG -> {
                    val pairs = (0 until x.attributeCount).associate { x.getAttributeName(it) to x.getAttributeValue(it) }
                    val said =
                        spaces.lastOrNull().orEmpty() +
                            pairs.filterKeys { it == "xmlns" || it.startsWith("xmlns:") }.mapKeys { it.key.substringAfter(':', "") }
                    val e = Element(x.name, pairs, said[x.name.substringBefore(':', "")])
                    if (open.isEmpty() && root != null) throw SAXException("more than one outermost element")
                    open.lastOrNull()?.inside?.add(e)
                    root = root ?: e
                    open += e
                    spaces += said
                }
                XmlPullParser.TEXT -> open.lastOrNull()?.inside?.add(Words(x.text))
                XmlPullParser.END_TAG ->
                    while (open.isNotEmpty()) {
                        spaces.removeAt(spaces.lastIndex)
                        if (open.removeAt(open.lastIndex).tagName == x.name) break
                    }
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        return Document(root?.takeIf { open.isEmpty() } ?: throw SAXException("not a whole XML file"))
    }
}

class SAXParserFactory private constructor() {
    var isNamespaceAware = false
    var isValidating = false

    fun setFeature(name: String, on: Boolean) {}

    fun newSAXParser(): SAXParser = SAXParser()

    companion object {
        fun newInstance(): SAXParserFactory = SAXParserFactory()
    }
}

/** Reads an XML file through once, telling of what it comes to. Nothing it points at outside itself is ever fetched. */
class SAXParser internal constructor() {
    fun parse(from: InputStream, to: DefaultHandler) = parse(InputSource(from), to)

    fun parse(from: InputSource, to: DefaultHandler) {
        val x = XmlPullParser()
        x.setInput(from.characterStream)
        var any = false
        to.startDocument()
        while (true) {
            when (x.next()) {
                XmlPullParser.START_TAG -> {
                    any = true
                    val said = Attributes((0 until x.attributeCount).map { x.getAttributeName(it) to x.getAttributeValue(it) })
                    to.startElement("", "", x.name, said)
                }
                XmlPullParser.TEXT -> x.text.toCharArray().let { to.characters(it, 0, it.size) }
                XmlPullParser.END_TAG -> to.endElement("", "", x.name)
                XmlPullParser.END_DOCUMENT -> break
            }
        }
        if (!any) throw SAXException("not an XML file")
        to.endDocument()
    }
}
