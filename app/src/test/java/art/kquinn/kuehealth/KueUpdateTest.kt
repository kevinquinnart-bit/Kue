// v2026.12.28
package art.kquinn.kuehealth

import java.io.File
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

    private companion object {
        val NEEDED =
            setOf(
                "android.permission.REQUEST_INSTALL_PACKAGES",
                "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION",
            )
    }
}
