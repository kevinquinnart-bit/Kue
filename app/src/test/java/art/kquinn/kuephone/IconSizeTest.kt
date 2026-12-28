// v2026.12.26
package art.kquinn.kuephone

import android.app.Application
import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Icons made smaller, by hand or to fit more of them, can always be made as big again: on the pages and in the dock.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class IconSizeTest {
    private val app: Application = RuntimeEnvironment.getApplication()
    private val saved
        get() = app.getSharedPreferences("phone", Context.MODE_PRIVATE)

    @Before
    fun up() {
        KueSettings.init(app)
        Phone.init(app)
        Phone.chooseIconStep(4)
        Phone.sizeDockIcons(100)
    }

    @Test
    fun `icons made small to fit more of them are as big as before with fewer again`() {
        Arrange.shrinkFor { Phone.iconDp <= 40 }
        assertEquals(40, Phone.iconDp)
        assertEquals(4, Phone.iconAsked)
        Phone.init(app)
        Arrange.shrinkFor { Phone.iconDp <= 58 }
        assertEquals(58, Phone.iconDp)
        Phone.chooseIconStep(2)
        Arrange.shrinkFor { true }
        assertEquals(46, Phone.iconDp)
    }

    @Test
    fun `the dock's icons go smaller and bigger, those on the pages staying as they are`() {
        val page = KueCard.iconDp
        assertEquals(page, Phone.dockIconDp)
        Phone.sizeDockIcons(-500)
        assertEquals(Phone.DOCK_ICONS.first, Phone.dockIconPct)
        assertEquals(page, KueCard.iconDp)
        Phone.init(app)
        assertEquals(Phone.DOCK_ICONS.first, Phone.dockIconPct)
        Phone.sizeDockIcons(130)
        assertEquals((page * 1.3f).toInt(), Phone.dockIconDp)
        Phone.sizeDockIcons(900, keep = false)
        assertEquals(Phone.DOCK_ICONS.last, Phone.dockIconPct)
        Phone.init(app)
        assertEquals(130, Phone.dockIconPct)
    }

    @Test
    fun `icons in a folder have a size of their own, with fewer to a line as they get bigger`() {
        Phone.chooseIconStep(1)
        Phone.sizeFolderIcons(100)
        assertEquals(56, Phone.folderIconDp)
        assertEquals(4, FolderIcons.fits(320, Phone.folderIconDp, 4))
        Phone.sizeFolderIcons(150)
        assertEquals(3, FolderIcons.fits(320, Phone.folderIconDp, 4))
        Phone.sizeFolderIcons(900, keep = false)
        assertEquals(Phone.FOLDER_ICONS.last, Phone.folderIconPct)
        assertEquals(2, FolderIcons.fits(320, Phone.folderIconDp, 4))
        assertEquals(40, Phone.iconDp)
        Phone.init(app)
        assertEquals(150, Phone.folderIconPct)
        Phone.sizeFolderIcons(100)
    }

    @Test
    fun `icons that were smaller by the old switch stay so, once`() {
        saved.edit().putBoolean("dockIconSame", false).commit()
        repeat(2) { Phone.init(app) }
        assertEquals(3, Phone.iconStep)
        Phone.chooseIconStep(4)
        Phone.init(app)
        assertEquals(4, Phone.iconStep)
    }
}
