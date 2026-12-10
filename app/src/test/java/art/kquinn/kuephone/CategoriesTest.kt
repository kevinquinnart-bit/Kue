package art.kquinn.kuephone

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoriesTest {
    private fun f(label: String, pkg: String, declared: Int = -1, browser: Boolean = false, game: Boolean = false) =
        Categories.Facts("$pkg/.Main", label, pkg, declared, game, browser)

    @Test
    fun kevinsAppsLandInHisKindOfFolders() {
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
    fun aLoneAppSitsOnItsOwnAndTheDockIsKept() {
        var n = 0
        val apps = listOf(
            f("Claude", "com.anthropic.claude"), f("ChatGPT", "com.openai.chatgpt"),
            f("Gmail", "com.google.android.gm"), f("WhatsApp", "com.whatsapp"),
        )
        val old = Layout(dock = listOf(AppItem("com.whatsapp/.Main")), widgets = listOf(WidgetSlot(3, 100)))
        val made = Categories.layoutFrom(old, apps) { "f" + n++ }
        assertEquals(2, made.home.size)
        val ai = made.home[0] as FolderItem
        assertEquals("AI", ai.name)
        assertEquals(listOf("com.openai.chatgpt/.Main", "com.anthropic.claude/.Main"), ai.apps)
        assertEquals("com.google.android.gm/.Main", (made.home[1] as AppItem).key)
        assertEquals(old.dock, made.dock)
        assertEquals(old.widgets, made.widgets)
        assertTrue(made.keys().count { it == "com.whatsapp/.Main" } == 1)
    }

    @Test
    fun pagesSplitAfterTheWidgets() {
        assertEquals(listOf(0 until 0), Paging.split(0, 10, 20))
        assertEquals(listOf(0 until 10, 10 until 30, 30 until 35), Paging.split(35, 10, 20))
        assertEquals(listOf(0 until 0, 0 until 5), Paging.split(5, 0, 20))
    }

    @Test
    fun foldersCanBeChangedAndKeepTheirLook() {
        val l = Layout(home = listOf(FolderItem("f", "News", listOf("b", "a")), AppItem("c")), dock = listOf(AppItem("d")))
        val coloured = l.setFolder("f") { it.copy(colour = 0xFF2F6FEDL, look = 2, cover = true) }
        assertEquals(coloured, Layout.fromJson(coloured.toJson()))
        val sorted = coloured.sortFolder("f") { it }
        assertEquals(listOf("a", "b"), sorted.folder("f")!!.apps)
        val picked = l.folderApps("f", listOf("a", "c", "d"))
        assertEquals(listOf("a", "c", "d"), picked.folder("f")!!.apps)
        assertTrue(picked.dock.isEmpty())
        assertEquals(1, picked.home.size)
        val shut = l.shutter("c", 9)
        assertEquals(mapOf("c" to 9), Layout.fromJson(shut.toJson())!!.shutters)
        assertTrue(shut.addWidget(WidgetSlot(9, 100)).removeWidget(9).shutters.isEmpty())
    }
}
