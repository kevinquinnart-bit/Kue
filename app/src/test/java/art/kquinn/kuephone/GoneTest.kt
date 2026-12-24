// v2026.12.24
package art.kquinn.kuephone

import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageInfo
import android.os.Looper
import android.os.Parcel
import android.os.Process
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** KuePhone started on a stand-in phone with an app on its home screen that has since been uninstalled. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp-xhdpi")
class GoneTest {
    /**
     * An app that can be opened, as Android hands it to a launcher (its makers are hidden, so they are found by name).
     */
    private fun openable(context: Context, pkg: String): LauncherActivityInfo {
        val app =
            ApplicationInfo().apply {
                packageName = pkg
                name = pkg
                flags = ApplicationInfo.FLAG_INSTALLED
                nonLocalizedLabel = pkg
                enabled = true
            }
        shadowOf(context.packageManager)
            .installPackage(
                PackageInfo().apply {
                    packageName = pkg
                    applicationInfo = app
                }
            )
        val activity =
            ActivityInfo().apply {
                packageName = pkg
                name = "$pkg.Main"
                applicationInfo = app
                nonLocalizedLabel = pkg
            }
        fun make(type: Class<*>, have: List<Any>): Any {
            val c =
                type.declaredConstructors.first { k ->
                    k.parameterTypes.none { it == Parcel::class.java } && k.parameterTypes.isNotEmpty()
                }
            c.isAccessible = true
            return c.newInstance(
                *c.parameterTypes
                    .map { t ->
                        have.firstOrNull { t.isInstance(it) }
                            ?: when (t) {
                                Boolean::class.javaPrimitiveType -> false
                                Float::class.javaPrimitiveType -> 1f
                                Long::class.javaPrimitiveType -> 0L
                                Int::class.javaPrimitiveType -> 0
                                else -> make(t, have)
                            }
                    }
                    .toTypedArray()
            )
        }
        return make(LauncherActivityInfo::class.java, listOf(context, activity, Process.myUserHandle()))
            as LauncherActivityInfo
    }

    private fun key(pkg: String) = ComponentName(pkg, "$pkg.Main").flattenToShortString()

    @Test
    fun anAppUninstalledWhileKuePhoneWasClosedLeavesNothingBehind() {
        val context = RuntimeEnvironment.getApplication()
        val launcher = shadowOf(context.getSystemService(LauncherApps::class.java))
        for (p in listOf("com.nuvio", "com.kue", "com.shop")) launcher.addActivity(
            Process.myUserHandle(),
            openable(context, p),
        )
        Phone.init(context)
        Pins.init(context)
        Store.init(context)
        Phone.markSortedOnce()
        Phone.markStarted()
        Phone.chooseLookUp(false)
        Phone.chooseCardApps(true)
        Phone.knowApps(listOf("com.nuvio", "com.old", "com.kue", "com.shop").map { key(it) }.toSet())
        val home =
            listOf(
                AppItem(key("com.nuvio")),
                AppItem(key("com.old")),
                FolderItem("kue", "Kue", listOf(key("com.kue"), key("com.old2"))),
                FolderItem("gone", "Old", listOf(key("com.old3"))),
                FolderItem("shop", "Shopping", listOf(key("com.shop"))),
                AppItem("pin:web:x"),
            )
        Store.grid = GridSize(8, 5)
        Store.update {
            Layout(
                home = home,
                dock = listOf(AppItem(key("com.old4"))),
                widgets = listOf(WidgetSlot(KueCard.ID, 600, 100, 0, 0, 0)),
                cardItems = home.map { it.id },
                pageCount = 2,
                gridded = true,
            )
        }
        // Started but never shown: the check is part of starting, and drawing the whole home screen takes minutes here.
        val activity = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().get()
        repeat(60) {
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            Thread.sleep(80)
        }
        assertEquals("the stand-in phone's apps weren't read", 3, Apps.all.size)
        val l = Store.layout
        val said = l.toString() + "\n" + Report.text(activity).takeLast(900)
        assertTrue("left behind: $said", l.keys().none { "com.old" in it })
        // The rest are where they were, the empty folder gone with its app.
        assertEquals(
            said,
            listOf("app:" + key("com.nuvio"), "kue", "shop", "app:pin:web:x"),
            l.cardItems.filter { it.startsWith("app:") || it == "kue" || it == "shop" || it == "gone" },
        )
        assertEquals(said, listOf(key("com.kue")), l.folder("kue")!!.apps)
        assertTrue("still counted as dealt with", Phone.knownApps!!.none { "com.old" in it })
    }
}
