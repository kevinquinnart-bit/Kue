package art.kquinn.kuesounds

import org.junit.Test

/** Temporary (probe branch only): KueSounds' own year reader on Wikipedia's live answer, as the phone asks it. */
class LiveWikiProbeTest {
    @Test fun fureys() {
        val q = java.net.URLEncoder.encode("The Fureys & Davey Arthur discography", "UTF-8")
        val url = "https://en.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&generator=search&gsrsearch=$q&gsrlimit=6" +
            "&prop=pageimages%7Crevisions&piprop=original&pilicense=any&rvprop=content&rvslots=main"
        val c = java.net.URI(url).toURL().openConnection() as java.net.HttpURLConnection
        c.setRequestProperty("User-Agent", "KueSounds probe")
        val json = c.inputStream.readBytes().decodeToString()
        println("PROBE titles: " + Covers.wikiTitles(json))
        for (artist in listOf("The Fureys & Davey Arthur", "The Fureys", "The Fureys and Davey Arthur")) {
            val r = runCatching { Covers.wikiListYear(json, artist, Covers.names(artist, "Steal Away")) }
            println("PROBE artist=" + artist + " names=" + Covers.names(artist, "Steal Away") + " -> " + (r.exceptionOrNull()?.let { it.toString() + " at " + it.stackTrace.take(6).joinToString(" | ") } ?: r.getOrNull().toString()))
        }
        val line = "*''Steal Away'', Banshee, 1983"
        val plain = Covers.wikiPlain(line.replace(Regex("^\\s*[*#:]+\\s*"), ""))
        println("PROBE plain=[" + plain + "] same=" + Covers.same(plain.substring(0, 10), "Steal Away"))
    }
}
