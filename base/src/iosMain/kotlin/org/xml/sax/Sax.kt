// v2026.12.30
package org.xml.sax

import java.io.Reader

open class SAXException(message: String? = null) : Exception(message)

class InputSource(val characterStream: Reader)

fun interface EntityResolver {
    fun resolveEntity(name: String?, address: String?): InputSource?
}

interface ErrorHandler
