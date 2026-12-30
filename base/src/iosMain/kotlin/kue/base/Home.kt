// v2026.12.30
package kue.base

import platform.Foundation.NSHomeDirectory

private const val ROOMS = "/Containers/Data/Application/"
private const val ID = 36

/** What the app's own folder is called now. */
private val mine = NSHomeDirectory().substringAfter(ROOMS, "").take(ID)

/**
 * An iPhone gives the app's folder another name each time the app is updated, so an address in it that was kept leads
 * nowhere then. This is [text] with any such address put right.
 */
internal fun housed(text: String): String = if (mine.length == ID) housed(text, mine) else text

internal fun housed(text: String, now: String): String {
    var at = text.indexOf(ROOMS)
    if (at < 0) return text
    val out = StringBuilder()
    var done = 0
    while (at >= 0) {
        val from = at + ROOMS.length
        val to = from + ID
        if (to > text.length) break
        // Only where a name of that kind stands.
        val fits = (0 until ID).all { i -> text[from + i].let { if (i in DASHES) it == '-' else it.isDigit() || it in 'A'..'F' } }
        if (fits) {
            out.append(text, done, from).append(now)
            done = to
        }
        at = text.indexOf(ROOMS, from)
    }
    return if (done == 0) text else out.append(text, done, text.length).toString()
}

private val DASHES = setOf(8, 13, 18, 23)
