// v2026.12.30
package org.xml.sax.helpers

import org.xml.sax.Attributes

/** Told of an XML file's tags and words as they are read, one after another. */
open class DefaultHandler {
    open fun startDocument() {}

    open fun endDocument() {}

    open fun startElement(uri: String?, localName: String?, qName: String, attributes: Attributes) {}

    open fun endElement(uri: String?, localName: String?, qName: String) {}

    open fun characters(ch: CharArray, start: Int, length: Int) {}
}
