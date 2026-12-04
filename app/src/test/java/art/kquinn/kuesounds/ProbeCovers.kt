package art.kquinn.kuesounds

import org.junit.Test

class ProbeCovers {
    @Test
    fun probe() {
        val songs = listOf(
            "The Dubliners" to "Molly Malone", "The Fureys" to "Ned Of The Hill", "The Killers" to "Shadowplay", "The Killers" to "Glamorous Indie Rock & Roll",
            "Erasure" to "Stop!", "James Horner" to "The Battle of Stirling", "Bob Seger" to "Shakedown", "The Dubliners" to "Swallow's Tail Reel",
        )
        for ((artist, title) in songs) {
            val hit = runCatching { Covers.song(artist, title) }.getOrNull()
            println("PROBE " + artist + " / " + title + " shops = " + (hit?.let { it.from + ": " + it.album } ?: "null"))
            val home = runCatching { Catalogue.findSongHome(title, artist) }.getOrNull()
            println("PROBE    catalogue album=" + home?.album?.let { it.title + " " + it.year } + " single=" + home?.single?.let { it.title + " " + it.year } + " first=" + home?.firstOut?.let { it.title + " " + it.year + " comp=" + it.compilation })
            if (hit != null) {
                val fr = runCatching { Covers.firstRelease(Covers.Lookup(title, artist, hit.album, hit.artist, hit.year, 0, 0, "", hit.cover, hit.cover, hit.from)) }
                    .fold({ it.album + " " + it.year + " · " + it.from + " · cover=" + (it.big != hit.cover) }, { "threw " + it })
                println("PROBE    firstRelease = " + fr)
            }
            Thread.sleep(1500)
        }
    }
}
