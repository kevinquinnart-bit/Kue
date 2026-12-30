// v2026.12.30
package org.w3c.dom

/** One part of an XML file, held in memory: an element, or the words in one. */
abstract class Node internal constructor() {
    abstract val textContent: String
}

internal class Words(override val textContent: String) : Node()

/** An element by its whole name, the part before its colon with it. */
class Element internal constructor(val tagName: String, private val pairs: Map<String, String>) : Node() {
    internal val inside = ArrayList<Node>()

    override val textContent: String
        get() = inside.joinToString("") { it.textContent }

    /** What it says of [name]; "" when it says nothing. */
    fun getAttribute(name: String): String = pairs[name].orEmpty()

    fun hasAttribute(name: String): Boolean = name in pairs

    /** Every element in it called [name], or every one there is for "*", in the order they come. */
    fun getElementsByTagName(name: String): NodeList {
        val out = ArrayList<Element>()
        fun look(e: Element) {
            for (n in e.inside) if (n is Element) {
                if (name == "*" || n.tagName == name) out += n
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

    fun item(i: Int): Node = all[i]
}

class Document internal constructor(val documentElement: Element) {
    private val whole = Element("#document", emptyMap()).apply { inside += documentElement }

    fun getElementsByTagName(name: String): NodeList = whole.getElementsByTagName(name)
}
