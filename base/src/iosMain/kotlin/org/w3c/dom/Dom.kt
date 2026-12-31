// v2026.12.31
package org.w3c.dom

/** One part of an XML file, held in memory: an element, or the words in one. */
abstract class Node internal constructor() {
    abstract val textContent: String
}

internal class Words(override val textContent: String) : Node()

/** An element by its whole name, the part before its colon with it. [space] is the address that part stands for. */
class Element internal constructor(
    val tagName: String,
    private val pairs: Map<String, String>,
    internal val space: String? = null,
) : Node() {
    internal val inside = ArrayList<Node>()

    override val textContent: String
        get() = inside.joinToString("") { it.textContent }

    /** What it says of [name]; "" when it says nothing. */
    fun getAttribute(name: String): String = pairs[name].orEmpty()

    fun hasAttribute(name: String): Boolean = name in pairs

    /** Every element in it called [name], or every one there is for "*", in the order they come. */
    fun getElementsByTagName(name: String): NodeList = all { name == "*" || it.tagName == name }

    /** The same by the short name alone, whatever stands before its colon, as long as that stands for [space]. */
    fun getElementsByTagNameNS(space: String?, name: String): NodeList = all {
        (name == "*" || it.tagName.substringAfter(':') == name) && (space == "*" || it.space.orEmpty() == space.orEmpty())
    }

    private fun all(wanted: (Element) -> Boolean): NodeList {
        val out = ArrayList<Element>()
        fun look(e: Element) {
            for (n in e.inside) if (n is Element) {
                if (wanted(n)) out += n
                look(n)
            }
        }
        look(this)
        return NodeList(out)
    }
}

class NodeList internal constructor(private val all: List<Node>) {
    val length: Int
        get() = all.size

    /** Nothing past the end. */
    fun item(i: Int): Node? = all.getOrNull(i)
}

class Document internal constructor(val documentElement: Element) {
    private val whole = Element("#document", emptyMap()).apply { inside += documentElement }

    fun getElementsByTagName(name: String): NodeList = whole.getElementsByTagName(name)

    fun getElementsByTagNameNS(space: String?, name: String): NodeList = whole.getElementsByTagNameNS(space, name)
}
