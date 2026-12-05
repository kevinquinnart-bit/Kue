package art.kquinn.kuesounds

/**
 * The report as pasted to Claude. A paste of 20,000 characters was cut off at its end (Kevin, 5 December 2026: the
 * report stopped mid-word at exactly 20,000 characters, losing the newest actions, the Discogs search among them). So the
 * record goes newest first, and the whole report is kept under [LIMIT]: what falls off is the oldest, and the report
 * says how many lines were left out.
 */
object ReportText {
    /** Under the 20,000 characters a paste was cut at, with room to spare. */
    const val LIMIT = 19_000

    /** [head] as it is, then [notes] (kept oldest first) newest first, the whole kept to [limit] characters. */
    fun build(head: List<String>, notes: List<String>, limit: Int = LIMIT): String {
        val out = StringBuilder()
        for (h in head) out.append(h).append('\n')
        out.append("Newest first:\n")
        val newest = notes.asReversed()
        var kept = 0
        for (n in newest) {
            // Room is kept for the closing line that says how many were left out.
            if (out.length + n.length + 1 > limit - 80) break
            out.append(n).append('\n')
            kept++
        }
        val left = newest.size - kept
        if (left > 0) out.append("(").append(left).append(" older lines left out, to keep the report under ").append(limit).append(" characters)\n")
        return out.toString().trimEnd('\n')
    }
}
