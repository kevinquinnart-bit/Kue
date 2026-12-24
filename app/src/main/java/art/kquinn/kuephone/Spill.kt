// v2026.12.24
package art.kquinn.kuephone

/*
 * Quick dial too full for its page carries on to the next. The first is where its people and sizes are chosen; what
 * doesn't fit on it is on another right after, and comes back when there is room again.
 */

/** The quick dial [id] carries on from, all the way back to the first; itself when it is one of its own. */
fun Layout.dialHead(id: Int): Int {
    var at = id
    for (n in 0..30) at = dialNext.entries.firstOrNull { it.value == at }?.key ?: return at
    return at
}

/** [id] and every quick dial it carries on in, in order. */
fun Layout.dialChain(id: Int): List<Int> {
    val out = arrayListOf(id)
    while (out.size < 30) out += dialNext[out.last()]?.takeIf { it !in out } ?: break
    return out
}

/** Everyone on quick dial [id] and those it carries on in. */
fun Layout.dialWhole(id: Int): List<Long> = dialChain(id).flatMap { dialFor(it) }.distinct()

/** The people of quick dial [id] chosen again: all on the first, shared out over the pages after ([flowDial]). */
fun Layout.withWholeDial(id: Int, people: List<Long>): Layout =
    dialChain(id).drop(1).fold(withDial(id, people)) { l, next -> l.withDial(next, emptyList()) }

/** A new empty page right after page [page]; the later ones move on by one. */
fun Layout.pageAfter(page: Int): Layout =
    copy(
        spots = spots.mapValues { (_, s) -> if (s.page > page) s.copy(page = s.page + 1) else s },
        widgets = widgets.map { if (it.page > page) it.copy(page = it.page + 1) else it },
        pageCount = pageCount + 1,
    )

/**
 * Quick dial [id] has places for [cap] people on its page: more than that go to the one it carries on in, on the next
 * page (an empty one there, else a new one), and people come back from there while it has room. One left with nobody
 * goes, and its page with it when nothing else is on it.
 */
fun Layout.flowDial(id: Int, cap: Int, g: GridSize): Layout {
    val slot = widgets.firstOrNull { it.widgetId == id } ?: return this
    if (id == 0 || slot.page < 0 || cap < 1) return this
    val next = dialNext[id]
    val here = dialFor(id)
    val after = next?.let { dialFor(it) }.orEmpty()
    val all = (here + after).distinct()
    if (all.size <= cap) {
        if (next == null) return this
        // The one after may itself carry on: that is then where this one does.
        val beyond = dialNext[next]
        if (beyond != null)
            return withDial(id, all)
                .copy(dialNext = dialNext - next + (id to beyond))
                .dropDial(next, g)
                .flowDial(id, cap, g)
        return withDial(id, all).dropDial(next, g)
    }
    if (next != null) return if (here.size == cap) this else withDial(id, all.take(cap)).withDial(next, all.drop(cap))
    val to = slot.page + 1
    val l = if (to < pageCount && pageIsEmpty(to)) this else pageAfter(slot.page)
    val made = l.addPanelWidget(Panels.DIAL, to)
    val new = made.panelWidgets.keys.min()
    return made
        .withDial(id, all.take(cap))
        .withDial(new, all.drop(cap))
        .copy(
            dialNext = made.dialNext + (id to new),
            panelStyles = made.panelStyles[id]?.let { made.panelStyles + (new to it) } ?: made.panelStyles,
        )
}

private fun Layout.dropDial(id: Int, g: GridSize): Layout {
    val page = widgets.firstOrNull { it.widgetId == id }?.page ?: return removePanelWidget(id)
    // Its place in the chain is already someone else's when it was in the middle.
    val l = removePanelWidget(id).let { it.copy(dialNext = dialNext.filter { (a, b) -> a != id && b != id }) }
    return if (page > 0 && l.pageCount > 1 && l.pageIsEmpty(page)) l.removePageAt(page, g) else l
}
