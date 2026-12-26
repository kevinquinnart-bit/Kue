// v2026.12.25
package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoriesTest {
    private fun f(label: String, pkg: String, declared: Int = -1, browser: Boolean = false, game: Boolean = false) =
        Categories.Facts("$pkg/.Main", label, pkg, declared, game, browser)

    @Test
    fun appsLandInTheirFolders() {
        assertEquals("Kue", Categories.folderOf(f("KueSounds", "art.kquinn.kuesounds")))
        assertEquals("Kue", Categories.folderOf(f("KuePhone", "art.kquinn.kuephone")))
        assertEquals("AI", Categories.folderOf(f("Claude", "com.anthropic.claude")))
        assertEquals("AI", Categories.folderOf(f("ChatGPT", "com.openai.chatgpt")))
        assertEquals("News", Categories.folderOf(f("Sky News", "com.bskyb.skynews.android")))
        assertEquals("News", Categories.folderOf(f("BBC News", "bbc.mobile.news.uk")))
        assertEquals("Sport", Categories.folderOf(f("Fantasy Football Scout", "com.example.ffs")))
        assertEquals("Travel", Categories.folderOf(f("Bolt", "ee.mtakso.client")))
        assertEquals("Travel", Categories.folderOf(f("Uber", "com.ubercab")))
        assertEquals("Health & Fitness", Categories.folderOf(f("NHS App", "com.nhs.online.nhsonline")))
        assertEquals("Phone & Messages", Categories.folderOf(f("WhatsApp", "com.whatsapp")))
        assertEquals("Money & Crypto", Categories.folderOf(f("MetaMask", "io.metamask")))
        assertEquals("Post & Parcels", Categories.folderOf(f("Royal Mail", "com.royalmail.app")))
        assertEquals("Post & Parcels", Categories.folderOf(f("Evri", "com.hermes.mobile")))
        assertEquals("Smart Home", Categories.folderOf(f("Tapo", "com.tplink.iot")))
        assertEquals("VPN & Security", Categories.folderOf(f("Proton VPN", "ch.protonvpn.android")))
        assertEquals("VPN & Security", Categories.folderOf(f("vpnify", "com.vpnify.app")))
        assertEquals("Tools", Categories.folderOf(f("Calculator", "com.google.android.calculator")))
        assertEquals("Tools", Categories.folderOf(f("Cx File Explorer", "com.cxinventor.file.explorer")))
        assertEquals("Shopping", Categories.folderOf(f("Temu", "com.einnovation.temu")))
        assertEquals("Developer", Categories.folderOf(f("GitHub", "com.github.android")))
        assertEquals("Music & Video", Categories.folderOf(f("YouTube", "com.google.android.youtube")))
        assertEquals("Food & Drink", Categories.folderOf(f("Caffè Nero", "com.caffenero.app")))
    }

    @Test
    fun androidsOwnKindBrowsersGoogleAndTheRest() {
        assertEquals("Browsers", Categories.folderOf(f("Firefox", "org.mozilla.firefox", browser = true)))
        assertEquals("Games", Categories.folderOf(f("Wordfeud", "com.hbwares.wordfeud.free", declared = 0)))
        assertEquals("Music & Video", Categories.folderOf(f("Some Player", "com.example.player2", declared = 1)))
        assertEquals("Google", Categories.folderOf(f("Gmail", "com.google.android.gm")))
        assertEquals("Misc", Categories.folderOf(f("Zebra Thing", "com.example.zzz")))
        assertEquals("Tools", Categories.folderOf(f("Bubble Level", "com.example.zzz")))
    }

    @Test
    fun moreAppsFoundAndWhatThePhoneSaysTheyDo() {
        assertEquals("Food & Drink", Categories.folderOf(f("Uber Eats", "com.ubercab.eats")))
        assertEquals("Google", Categories.folderOf(f("Google Play Store", "com.android.vending")))
        assertEquals("Tools", Categories.folderOf(f("SIM Toolkit", "com.android.stk")))
        assertEquals("Smart Home", Categories.folderOf(f("SmartLife", "com.example.abc")))
        assertEquals("Travel", Categories.folderOf(f("Trainline", "com.example.abc")))
        assertEquals("Browsers", Categories.folderOf(f("Chrome", "com.android.chrome", browser = true)))
        // Nothing in the name or package: what the phone says the app does decides.
        fun r(vararg roles: String) = Categories.Facts("p/.M", "Qwzx", "com.example.qwzx", roles = roles.toSet())
        assertEquals("Phone & Messages", Categories.folderOf(r(Categories.ROLE_DIAL)))
        assertEquals("Music & Video", Categories.folderOf(r(Categories.ROLE_AUDIO)))
        assertEquals("Photos & Camera", Categories.folderOf(r(Categories.ROLE_CAMERA, Categories.ROLE_PDF)))
        assertEquals("Office", Categories.folderOf(r(Categories.ROLE_PDF)))
        assertEquals("Misc", Categories.folderOf(r()))
        // A rule's answer isn't changed by what the phone says.
        assertEquals(
            "AI",
            Categories.folderOf(
                Categories.Facts("c/.M", "Claude", "com.anthropic.claude", roles = setOf(Categories.ROLE_PDF))
            ),
        )
    }

    @Test
    fun ownChoiceWins() {
        try {
            Categories.chosen = mapOf("com.example.qwzx" to "Tools", "com.whatsapp" to "Social Media")
            assertEquals("Tools", Categories.folderOf(f("Qwzx", "com.example.qwzx")))
            assertEquals("Social Media", Categories.folderOf(f("WhatsApp", "com.whatsapp")))
        } finally {
            Categories.chosen = emptyMap()
        }
    }

    @Test
    fun theTwoPhoneFoldersBecomeOneAndChromeGoesToItsFolder() {
        val l =
            Layout(
                home = listOf(FolderItem("b", "Browsers", listOf("firefox")), AppItem("x")),
                dock =
                    listOf(
                        FolderItem("pc", "Phone & Contacts", listOf("chrome", "dialer", "msgs", "contacts")),
                        AppItem("cam"),
                        FolderItem("pm", "Phone & Messages", listOf("orca", "tg", "wa", "cv")),
                    ),
            )
        val one = Categories.mergePhone(l)
        assertEquals(2, one.dock.size)
        val phone = one.dock[0] as FolderItem
        assertEquals("Phone & Messages", phone.name)
        assertEquals(listOf("chrome", "dialer", "msgs", "contacts", "orca", "tg", "wa", "cv"), phone.apps)
        val moved = Categories.refile(one, listOf("chrome" to "Browsers"), card = false) { "new" }
        assertEquals(listOf("dialer", "msgs", "contacts", "orca", "tg", "wa", "cv"), moved.folder("pc")!!.apps)
        assertEquals(listOf("firefox", "chrome"), moved.folder("b")!!.apps)
        assertEquals(1, moved.keys().count { it == "chrome" })
    }

    @Test
    fun miscAppsGoToTheirFoldersOneAloneToo() {
        val l =
            Layout(
                home =
                    listOf(
                        FolderItem("m", "Misc", listOf("a", "b", "c", "d", "e")),
                        FolderItem("t", "Tools", listOf("t1", "t2")),
                    )
            )
        var n = 0
        val out =
            Categories.refile(
                l,
                listOf("a" to "Tools", "b" to "Travel", "c" to "Travel", "d" to "News"),
                card = false,
            ) {
                "n" + n++
            }
        assertEquals(listOf("t1", "t2", "a"), out.folder("t")!!.apps)
        val travel = out.home.filterIsInstance<FolderItem>().first { it.name == "Travel" }
        assertEquals(listOf("b", "c"), travel.apps)
        assertEquals("News", out.folderOf("d")!!.name)
        assertEquals("Misc", out.folderOf("e")!!.name)
        // Nothing is loose on the home screen: every app is in a folder.
        assertTrue(out.home.all { it is FolderItem })
        assertEquals(setOf("a", "b", "c", "d", "e", "t1", "t2"), out.keys())
    }

    @Test
    fun aNewAppKeepsItsIconAndGoesInItsFolderAsWell() {
        val l =
            Layout(
                home = listOf(AppItem("x"), FolderItem("t", "Tools", listOf("t1", "t2"), look = 3)),
                spots = mapOf("app:x" to Spot(0, 3, 2)),
            )
        val inTools = Categories.refile(l, listOf("x" to "Tools"), card = false) { "f" }
        assertEquals(listOf("t1", "t2", "x"), inTools.folder("t")!!.apps)
        assertTrue(inTools.hasIcon("x"))
        assertEquals(Spot(0, 3, 2), inTools.spots["app:x"])
        val made = Categories.refile(l, listOf("x" to "Travel"), card = false) { "f" }
        assertEquals("Travel", made.folderOf("x")!!.name)
        assertTrue(made.hasIcon("x"))
        // It looks like the others, and stays a folder with its one app.
        assertEquals(3, made.folder("f")!!.look)
        assertEquals(made.folder("f"), made.tidyFolders().folder("f"))
        // Its icon taken off: still in its folder.
        assertEquals("Travel", made.remove("app:x").folderOf("x")!!.name)
        // Into the card when the card holds the apps.
        val card =
            Categories.refile(
                l.copy(widgets = listOf(WidgetSlot(KueCard.ID, 300, 100, 0))),
                listOf("x" to "Travel"),
                card = true,
            ) {
                "f"
            }
        assertEquals(listOf("f"), card.cardItems)
    }

    @Test
    fun everyAppInNoFolderIsFoundAndFiled() {
        val facts =
            listOf(
                f("Claude", "com.anthropic.claude"),
                f("Zebra Thing", "com.example.zzz"),
                f("Gmail", "com.google.android.gm"),
                f("WhatsApp", "com.whatsapp"),
            )
        val l =
            Layout(
                home =
                    listOf(
                        FolderItem("ai", "AI", listOf("com.anthropic.claude/.Main")),
                        AppItem("com.example.zzz/.Main"),
                    ),
                dock = listOf(AppItem("com.whatsapp/.Main")),
            )
        val moves = Categories.unfiled(l, facts)
        assertEquals(
            setOf(
                "com.example.zzz/.Main" to "Misc",
                "com.google.android.gm/.Main" to "Google",
                "com.whatsapp/.Main" to "Phone & Messages",
            ),
            moves.toSet(),
        )
        var n = 0
        val out = Categories.refile(l, moves, card = false) { "n" + n++ }
        assertTrue(Categories.unfiled(out, facts).isEmpty())
        // The dock and the loose icon are as they were.
        assertEquals(l.dock, out.dock)
        assertTrue(out.hasIcon("com.example.zzz/.Main"))
    }

    @Test
    fun theSortPutsEveryAppInAFolderAndKeepsTheDock() {
        var n = 0
        val apps =
            listOf(
                f("Claude", "com.anthropic.claude"),
                f("ChatGPT", "com.openai.chatgpt"),
                f("Gmail", "com.google.android.gm"),
                f("WhatsApp", "com.whatsapp"),
            )
        val old = Layout(dock = listOf(AppItem("com.whatsapp/.Main")), widgets = listOf(WidgetSlot(3, 100)))
        val made = Categories.layoutFrom(old, apps) { "f" + n++ }
        assertEquals(listOf("Phone & Messages", "AI", "Google"), made.home.map { (it as FolderItem).name })
        assertEquals(
            listOf("com.openai.chatgpt/.Main", "com.anthropic.claude/.Main"),
            (made.home[1] as FolderItem).apps,
        )
        assertEquals(old.dock, made.dock)
        assertEquals(old.widgets, made.widgets)
        // A phone folder in the dock takes the rest of its kind, not a second one.
        val dock = Layout(dock = listOf(FolderItem("p", "Phone & Messages", listOf("dialer"))))
        val two = Categories.layoutFrom(dock, apps) { "g" + n++ }
        assertEquals(listOf("dialer", "com.whatsapp/.Main"), two.folder("p")!!.apps)
        assertEquals(listOf("AI", "Google"), two.home.map { (it as FolderItem).name })
    }

    @Test
    fun pagesSplitAfterTheWidgets() {
        assertEquals(listOf(0 until 0), Paging.split(0, 10, 20))
        assertEquals(listOf(0 until 10, 10 until 30, 30 until 35), Paging.split(35, 10, 20))
        assertEquals(listOf(0 until 0, 0 until 5), Paging.split(5, 0, 20))
    }

    @Test
    fun foldersCanBeChangedAndKeepTheirLook() {
        val l =
            Layout(home = listOf(FolderItem("f", "News", listOf("b", "a")), AppItem("c")), dock = listOf(AppItem("d")))
        val coloured = l.setFolder("f") { it.copy(colour = 0xFF2F6FEDL, look = 2, cover = true) }
        assertEquals(coloured, Layout.fromJson(coloured.toJson()))
        val sorted = coloured.setFolder("f") { it.copy(order = FolderOrder.A_TO_Z) }.foldersInOrder({ it }, { 0 })
        assertEquals(listOf("a", "b"), sorted.folder("f")!!.apps)
        val picked = l.folderApps("f", listOf("a", "c", "d"))
        assertEquals(listOf("a", "c", "d"), picked.folder("f")!!.apps)
        // Their own icons stay.
        assertEquals(l.dock, picked.dock)
        assertEquals(2, picked.home.size)
        val shut = l.shutter("c", 9)
        assertEquals(mapOf("c" to 9), Layout.fromJson(shut.toJson())!!.shutters)
        assertTrue(shut.addWidget(WidgetSlot(9, 100)).removeWidget(9).shutters.isEmpty())
    }

    @Test
    fun playStoreCategoryPlacesWhatNothingElseDoes() {
        // The person's own: mobile networks to the phone folder.
        assertEquals("Phone & Messages", Categories.folderOf(f("giffgaff", "com.giffgaff.mobile")))
        assertEquals("Phone & Messages", Categories.folderOf(f("SMARTY", "uk.co.example.app")))
        // An app nothing knows: Misc, until its Play Store category is known.
        val odd = f("Zorblex", "com.zorblex.app")
        assertEquals("Misc", Categories.folderOf(odd))
        Categories.store = mapOf("com.zorblex.app" to "FINANCE")
        assertEquals("Money & Crypto", Categories.folderOf(odd))
        Categories.store = mapOf("com.zorblex.app" to "GAME_PUZZLE")
        assertEquals("Games", Categories.folderOf(odd))
        Categories.store = mapOf("com.zorblex.app" to "LIFESTYLE")
        assertEquals("Misc", Categories.folderOf(odd))
        Categories.store = emptyMap()
        // The Play Store page's own words.
        assertEquals(
            "SOCIAL",
            StoreLookup.parse(
                """<script type="application/ld+json">{"@type":"SoftwareApplication","applicationCategory":"SOCIAL"}</script>"""
            ),
        )
        assertEquals("TOOLS", StoreLookup.parse("""<a href="/store/apps/category/TOOLS">Tools</a>"""))
        assertEquals(null, StoreLookup.parse("<html></html>"))
    }
}
