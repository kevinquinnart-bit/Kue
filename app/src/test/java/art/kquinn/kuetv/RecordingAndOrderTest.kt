// v2026.12.27
package art.kquinn.kuetv

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The same episode known again, channels moved by hand, made subtitles set in lines. */
class RecordingAndOrderTest {
    private val hour = 60 * 60_000L
    private val words =
        "Laura Hamilton helps a couple from Leeds find a holiday home on the Costa Blanca with a budget of 120,000 pounds."

    private fun p(title: String, about: String, at: Long) = Programme(title, about, at, at + hour, "")

    @Test
    fun sameEpisodeOnTwoChannelsIsOne() {
        val c4 = p("A Place in the Sun", words + " [S]", 10 * hour)
        val seven = p("A Place In The Sun", words, 90 * hour)
        assertEquals(Episodes.key(c4, listOf(c4)), Episodes.key(seven, listOf(seven)))
        assertTrue(Episodes.key(c4, listOf(c4)).startsWith("a place in the sun|"))
    }

    @Test
    fun differentEpisodesDiffer() {
        val a = p("A Place in the Sun", words, 0)
        val b = p("A Place in the Sun", words.replace("Leeds", "Hull").replace("Costa Blanca", "Algarve"), hour)
        assertNotEquals(Episodes.key(a, listOf(a, b)), Episodes.key(b, listOf(a, b)))
    }

    @Test
    fun numbersWinOverWords() {
        val a = p("A Place in the Sun", "S22 Ep14 Something said here.", 0)
        val b = p("A Place in the Sun", "(S22, Ep14) Something else said there.", hour)
        assertEquals("a place in the sun|s22e14", Episodes.key(a, listOf(a, b)))
        assertEquals(Episodes.key(a, listOf(a)), Episodes.key(b, listOf(b)))
    }

    /** The same general words on every showing in a day say nothing about which it is: recorded, not skipped. */
    @Test
    fun generalWordsTellNothing() {
        val day =
            (12..16).map {
                p(
                    "A Place in the Sun",
                    "Property show helping house hunters to find their dream home in the sun.",
                    it * hour,
                )
            }
        day.forEach { assertEquals("", Episodes.key(it, day)) }
        assertEquals("", Episodes.key(p("News", "The latest.", 0), emptyList()))
    }

    @Test
    fun showingsCarryTheirEpisode() {
        val listing = listOf(p("A Place in the Sun", words, 5 * hour))
        val t =
            SeriesLinks.showings(
                    SeriesLinks.Link("1", "Channel 4", "http://x/1.ts", "A Place in the Sun", RecordOn.CLOUD),
                    listing,
                    0,
                )
                .single()
        assertTrue(t.series && t.ep.isNotEmpty())
        assertEquals(t, Timed.fromJson(t.toJson()))
        assertFalse(
            Timed.fromJson("{\"id\":1,\"channel\":\"a\",\"title\":\"b\",\"url\":\"u\",\"start\":1,\"stop\":2}")!!.series
        )
    }

    @Test
    fun movedChannelsStayAndNewOnesFollow() {
        val list = listOf("a", "b", "c", "d", "e")
        val order = ChannelOrder.moved(list, 3, 1, 0)
        assertEquals(listOf("a", "d", "b", "c"), order)
        assertEquals(
            listOf("a", "d", "b", "c", "new", "e"),
            ChannelOrder.apply(listOf("new", "a", "b", "c", "d", "e"), order) { it },
        )
        // A later move higher up keeps what was placed below.
        assertEquals(listOf("d", "a", "b", "c"), ChannelOrder.moved(listOf("a", "d", "b", "c", "e"), 1, 0, 4))
    }

    @Test
    fun madeSubtitlesStayInTwoLines() {
        assertEquals("one two", CaptionLines.last("one two"))
        val long = "Yet these thoughts affected Hester Prynne less with hope than apprehension and then some more"
        val shown = CaptionLines.last(long)
        assertEquals(2, shown.lines().size)
        assertTrue(shown.lines().all { it.length <= CaptionLines.WIDTH })
        assertTrue(shown.endsWith("more"))
        val mono = CaptionLines.mono(shortArrayOf(16384, 0, -32768, -32768), 2)
        assertEquals(0.25f, mono[0], 0.001f)
        assertEquals(-1f, mono[1], 0.001f)
    }

    @Test
    fun recorderSaysWhatItHasAndWhereItRecordsFrom() {
        val s =
            CloudRecorder.readStatus(
                "{\"free_gb\":140,\"plans\":2,\"have\":[7],\"recording\":[{\"id\":\"3\",\"title\":\"T\",\"channel\":\"C\",\"start\":1000,\"until\":5,\"provider\":true}],\"failed\":[{\"title\":\"X\",\"why\":\"blocked\"}]}"
            )
        assertEquals(setOf(7), s.have)
        assertTrue(s.recording.single().provider)
        assertEquals(listOf("X (blocked)"), s.failed)
    }

    /** Lost packets are counted; whole ones, repeats and empty ones aren't. */
    @Test
    fun missingPiecesAreCounted() {
        fun packet(cc: Int, pid: Int = 256, payload: Boolean = true) =
            ByteArray(188).also {
                it[0] = 0x47
                it[1] = (pid shr 8).toByte()
                it[2] = pid.toByte()
                it[3] = ((if (payload) 0x10 else 0x20) or cc).toByte()
            }
        val r = TsRejoin()
        fun send(vararg p: ByteArray) = p.forEach { r.feed(it, 188) { _, _, _ -> } }
        send(
            packet(14),
            packet(15),
            packet(0),
            packet(0),
            packet(1),
            packet(9, 0x1FFF),
            packet(7, 256, payload = false),
            packet(2),
        )
        assertEquals(0, r.losses)
        send(packet(5), packet(6))
        assertEquals(1, r.losses)
        r.rejoin()
        send(packet(12))
        assertEquals(1, r.losses)
    }

    @Test
    fun bbcChannelsHaveIplayer() {
        for (n in listOf("BBC Four", "BBC 4 HD", "UK: BBC FOUR FHD", "BBC Four (Freeview)", "BBC 4 [RAW]")) {
            assertEquals(n, "BBC iPlayer", CatchUpApps.appFor(n)?.title)
            assertEquals(n, "https://www.bbc.co.uk/iplayer/live/bbcfour", CatchUpApps.iplayerLive(n))
        }
        assertEquals(null, CatchUpApps.iplayerLive("ITV 4"))
    }

    /** Made subtitles on at one device before it was shared: on goes across, off doesn't come back. */
    @Test
    fun madeSubtitlesOnGoesAcross() {
        val on = mapOf("madeSubtitles" to Sync.Part(1, "on"))
        val off = mapOf("madeSubtitles" to Sync.Part(1, "-"))
        assertEquals(setOf("madeSubtitles"), Sync.newer(off, on).keys)
        assertTrue(Sync.newer(on, off).isEmpty())
        // Switched off later: that goes across.
        assertEquals(setOf("madeSubtitles"), Sync.newer(on, mapOf("madeSubtitles" to Sync.Part(9, "-"))).keys)
    }

    private fun plan(id: Int, title: String, series: Boolean, start: Long = hour, channel: String = "Virgin Four") =
        Timed(id, channel, title, "http://p/$id", start, start + hour, series = series)

    /** Taking off "every showing" takes off the showings already set; ones left behind earlier go too. */
    @Test
    fun nothingOfASeriesIsLeftBehind() {
        val all =
            listOf(
                plan(1, "Judge Judy", true),
                plan(2, "Judge Judy", true, 5 * hour),
                plan(3, "News", false),
                plan(4, "A Place in the Sun", true, channel = "4 Seven"),
            )
        assertEquals(listOf(1, 2), RecordPlans.ofSeries(all, "virgin four ", "Judge Judy").map { it.id })
        val links = listOf(SeriesLinks.Link("9", "4 Seven", "http://p/4", "A Place in the Sun", "cloud"))
        assertEquals(listOf(1, 2), RecordPlans.orphans(all, links).map { it.id })
    }

    /** The same showing whichever of a channel's versions it was set from. */
    @Test
    fun sameShowingWhateverItsAddress() {
        assertTrue(Timed.sameShowing(plan(1, "Judge Judy", true), "Virgin Four", hour + 5_000))
        assertFalse(Timed.sameShowing(plan(1, "Judge Judy", true), "Virgin Four", 2 * hour))
    }

    @Test
    fun plansCarryTheirDescription() {
        val p = plan(1, "Judge Judy", true).copy(about = "A \"woman\" sues.")
        assertEquals(p, Timed.fromJson(p.toJson()))
    }

    @Test
    fun readsWhatTheRecorderIsDoing() {
        val s =
            CloudRecorder.readStatus(
                """{"version":5,"free_gb":120.5,"plans":2,"recording":[{"id":"77","title":"Judge Judy","channel":"Virgin Four","start":1798057800000,"until":1798059600000,"provider":true}],"failed":[],"have":[],"bad":["http://free/v4"]}"""
            )
        assertEquals(77, s.recording.single().planId)
        assertEquals(1798057800000, s.recording.single().startMs)
        assertEquals("77-1798057800", s.recording.single().id)
        assertEquals(setOf("http://free/v4"), s.bad)
    }

    @Test
    fun howFarPlayedInWords() {
        assertEquals("Watched", Played(true, 0.4f).words)
        assertEquals("43%", Played(false, 0.434f).words)
        assertEquals("1%", Played(false, 0.001f).words)
        assertEquals("Unplayed", Played(false, null).words)
    }

    /** Tiles fill their rows with none left alone; a line of words takes a row to itself. */
    @Test
    fun tilesFillTheirRows() {
        assertEquals(listOf(listOf(0, 1), listOf(2, 3)), tileRows(List(4) { true }, 3))
        assertEquals(listOf(listOf(0, 1, 2), listOf(3, 4), listOf(5, 6)), tileRows(List(7) { true }, 3))
        assertEquals(listOf(listOf(0), listOf(1), listOf(2, 3)), tileRows(listOf(true, false, true, true), 3))
        assertEquals(emptyList<List<Int>>(), tileRows(emptyList(), 3))
    }

    @Test
    fun theBritishShowsPicture() {
        val text =
            """[{"show":{"name":"A Place in the Sun","network":{"country":{"code":"US"}},"image":{"original":"us.jpg"}}},{"show":{"name":"A Place in the Sun: Winter Sun","network":{"country":{"code":"GB"}},"image":{"original":"winter.jpg"}}},{"show":{"name":"A Place in the Sun","network":{"country":{"code":"GB"}},"image":{"medium":"m.jpg","original":"gb.jpg"}}}]"""
        assertEquals("gb.jpg", CatchUpApps.mazePicture(text, "A Place In The Sun"))
        assertEquals(null, CatchUpApps.mazePicture(text, "Judge Judy"))
    }

    @Test
    fun whatIsOnIsLookedUpByItsOwnName() {
        assertEquals("The Banshees of Inisherin", CatchUpApps.bareTitle("FILM: The Banshees of Inisherin (2022)"))
        assertEquals("EastEnders", CatchUpApps.bareTitle("New: EastEnders"))
        assertEquals("Newsnight", CatchUpApps.bareTitle(" Newsnight "))
        assertEquals("Live at the Apollo", CatchUpApps.bareTitle("Live at the Apollo"))
    }

    /** Made subtitles come back after a rest, three times, and from new on another channel. */
    @Test
    fun madeSubtitlesComeBack() {
        AutoSubs.fresh()
        repeat(3) {
            AutoSubs.rest()
            assertTrue(AutoSubs.tooSlow)
            assertFalse(AutoSubs.givenUp)
            AutoSubs.again()
            assertFalse(AutoSubs.tooSlow)
        }
        AutoSubs.rest()
        AutoSubs.again()
        assertTrue("given up for this one", AutoSubs.tooSlow && AutoSubs.givenUp)
        AutoSubs.fresh()
        assertFalse(AutoSubs.tooSlow)
    }

    /** Hardy Bucks, wished for before RTÉ2 lists it: each episode once, not again on another channel. */
    @Test
    fun wishedForIsFoundWhenListed() {
        assertTrue(Wishes.fits("Hardy Bucks", "hardy bucks"))
        assertTrue(Wishes.fits("New: Hardy Bucks", "Hardy Bucks"))
        assertTrue(Wishes.fits("Hardy Bucks: The Return", "Hardy Bucks"))
        assertFalse(Wishes.fits("The Hardy Bucks Movie", "Hardy Bucks"))
        assertFalse(Wishes.fits("News", ""))
        val a = p("Hardy Bucks", "S5 Ep1 The lads are back in Castletown.", 5 * hour)
        val b = p("Hardy Bucks", "S5 Ep2 Eddie gets a phone.", 10 * hour)
        val guides =
            listOf(
                Triple("RTE Two", "http://p/2", listOf(a, b, p("Nine News", "", 7 * hour))),
                Triple(
                    "RTE Two +1",
                    "http://p/21",
                    listOf(
                        a.copy(startMs = 6 * hour, stopMs = 7 * hour),
                        b.copy(startMs = 11 * hour, stopMs = 12 * hour),
                    ),
                ),
            )
        val set = Wishes.showings("Hardy Bucks", guides, hour, "cloud")
        assertEquals(listOf("RTE Two" to 5 * hour, "RTE Two" to 10 * hour), set.map { it.channel to it.startMs })
        assertTrue(set.all { it.series && it.ep.isNotEmpty() && it.where == "cloud" })
        // Taking off a series set elsewhere leaves these alone.
        assertEquals(emptyList<Timed>(), RecordPlans.orphans(set, emptyList(), listOf("Hardy Bucks")))
        assertEquals(2, RecordPlans.orphans(set, emptyList()).size)
    }

    /** Where the guide doesn't say which episode it is, only the first channel is recorded. */
    @Test
    fun wishedForWithNoEpisodeNamed() {
        val one = p("Hardy Bucks", "", 5 * hour)
        val set =
            Wishes.showings(
                "Hardy Bucks",
                listOf(
                    Triple("A", "http://p/a", listOf(one)),
                    Triple("B", "http://p/b", listOf(one.copy(startMs = 6 * hour, stopMs = 7 * hour))),
                ),
                hour,
                "tv",
            )
        assertEquals(listOf("A"), set.map { it.channel })
    }

    /** Who shows a programme, and which country's player that is. */
    @Test
    fun eachCountrysOwnPlayers() {
        val text =
            """[{"show":{"name":"Hardy Bucks","network":{"name":"RTÉ Two","country":{"code":"IE"}},"webChannel":null}},{"show":{"name":"Hardy","network":{"name":"NBC"}}}]"""
        assertEquals(
            listOf("Hardy Bucks" to "RTÉ Two"),
            LocalPlayers.broadcasters(text, "hardy bucks").map { it.title to it.network },
        )
        assertEquals("RTÉ Player", LocalPlayers.playerOf("RTÉ Two")?.title)
        assertEquals("RTÉ Player", LocalPlayers.playerOf("RTÉ Player")?.title)
        assertEquals("BBC iPlayer", LocalPlayers.playerOf("BBC Three")?.title)
        assertEquals("BBC iPlayer", LocalPlayers.playerOf("BBC iPlayer")?.title)
        assertEquals("5 (Channel 5)", LocalPlayers.playerOf("My5")?.title)
        assertEquals(null, LocalPlayers.playerOf("Netflix"))
        fun offer(title: String, service: String) =
            StreamingSearch.Offer(title, "2010", "", true, service, "https://x", null)
        val offers =
            listOf(
                offer("Gavin & Stacey", "BBC iPlayer"),
                offer("Gavin & Stacey", "Netflix"),
                offer("Stacey Dooley", "BBC iPlayer"),
            )
        assertEquals(listOf("BBC iPlayer"), LocalPlayers.listed(offers, "gavin and stacey").map { it.first.title })
    }

    /** Every country's player is shown; one from elsewhere says where it plays. */
    @Test
    fun saysWhereAPlayerPlays() {
        fun app(t: String) = TvAppList.all.first { it.title == t }
        assertEquals("plays in Ireland", LocalPlayers.note(app("RTÉ Player"), TvAppList.UK))
        assertEquals("plays in the UK", LocalPlayers.note(app("BBC iPlayer"), TvAppList.IRELAND))
        assertEquals("", LocalPlayers.note(app("BBC iPlayer"), TvAppList.UK))
        assertEquals("", LocalPlayers.note(RteCatchUp.Show("1", "Fair City", "", true)))
        assertEquals(
            "plays on the island of Ireland",
            LocalPlayers.note(RteCatchUp.Show("1", "Hardy Bucks", "", false, island = true)),
        )
        assertEquals(
            "plays in the Republic only",
            LocalPlayers.note(RteCatchUp.Show("1", "Beyond Paradise", "", false, tags = "ROI, connectedtv")),
        )
        assertEquals(
            "only said when RTÉ says so",
            "plays in Ireland",
            LocalPlayers.note(RteCatchUp.Show("1", "Beyond Paradise", "", false, tags = "connectedtv")),
        )
    }

    /** A player's row has the show's photo and details. */
    @Test
    fun playersShowTheDetails() {
        val text =
            """[{"show":{"name":"The Lads","genres":["Comedy"],"premiered":"2010-10-10","averageRuntime":30,"rating":{"average":null},"image":{"medium":"https://x/m.jpg","original":"https://x/o.jpg"},"summary":"<p><b>The Lads</b> live &amp; work in a town.</p>","network":{"name":"RTÉ2"},"webChannel":null}},{"show":{"name":"The Lads","image":null,"summary":null,"premiered":null,"genres":[],"network":{"name":"BBC Three"}}}]"""
        val (irish, british) = LocalPlayers.broadcasters(text, "the lads")
        assertEquals("https://x/m.jpg", irish.poster)
        assertEquals("The Lads live & work in a town.", irish.about.plot)
        assertEquals("2010 · Comedy · 30 min", irish.about.line)
        assertEquals("BBC Three", british.network)
        assertTrue(british.poster.isEmpty() && british.about.isEmpty)
    }
}
