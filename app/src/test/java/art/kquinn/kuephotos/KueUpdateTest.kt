// v2026.12.31
package art.kquinn.kuephotos

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What Android has to be told for updates to go on without a question. Left out, they ask each time and say nothing.
 */
class KueUpdateTest {
    private fun manifest(of: String) = File("src/$of/AndroidManifest.xml").readText()

    @Test
    fun updatesNeedNoQuestion() = NEEDED.forEach {
        assertTrue(it, "<uses-permission android:name=\"$it\" />" in manifest("main"))
    }

    /** Google Play puts its own updates on, and doesn't take an app that asks to. */
    @Test
    fun theStoresVersionAsksForNeither() {
        val left =
            "\"([^\"]+)\" tools:node=\"remove\"".toRegex().findAll(manifest("play")).map { it.groupValues[1] }.toSet()
        assertTrue("$left", left.containsAll(NEEDED))
    }

    /** A download that the app is left in the middle of has a job, which Android throws out without these. */
    @Test
    fun aDownloadIsSeenThrough() {
        val job = manifest("main").substringAfter("android:name=\".UpdateJob\"", "").substringBefore("/>")
        assertTrue(job, "android.permission.BIND_JOB_SERVICE" in job)
        assertTrue("android.permission.ACCESS_NETWORK_STATE" in manifest("main"))
    }

    /** A job that lasts through a restart of the phone needs this: without it Android refuses the job. */
    @Test
    fun theLookOnceADayMayLast() {
        assertTrue("android.permission.RECEIVE_BOOT_COMPLETED" in manifest("main"))
    }

    /** The list of what an app runs is only put on with the build that it was made for. */
    @Test
    fun aListSaysWhichBuildItIsFor() {
        fun list(name: String, inside: String) =
            ByteArrayOutputStream()
                .also { out ->
                    ZipOutputStream(out).use { zip ->
                        zip.putNextEntry(ZipEntry("primary.prof"))
                        zip.write(ByteArray(20))
                        zip.putNextEntry(ZipEntry(name))
                        zip.write(inside.toByteArray())
                    }
                }
                .toByteArray()
        val said = "{\"packageName\":\"art.kquinn.app\",\"versionCode\":427}"
        assertEquals(427, KueUpdate.buildOf(list("manifest.json", said)))
        assertNull(KueUpdate.buildOf(list("other.json", said)))
        assertNull(KueUpdate.buildOf(list("manifest.json", "")))
        assertNull(KueUpdate.buildOf(ByteArray(0)))
    }

    private companion object {
        val NEEDED =
            setOf(
                "android.permission.REQUEST_INSTALL_PACKAGES",
                "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION",
            )
    }
}
