// v2026.12.31.2
package art.kquinn.kuetv

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.PowerManager
import android.os.SystemClock
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Updates going on by themselves once the app is left: when they do, and what they wait for. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class KueUpdateTest {
    private val app: Context = RuntimeEnvironment.getApplication()
    private val receiver = UpdateReceiver::class.java
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val jobs = app.getSystemService(JobScheduler::class.java)
    private val said = ArrayList<String>()

    /** On a phone that lets the app update itself, with an update in the installer. */
    @Before
    fun anUpdateIsWaiting() {
        val packages = shadowOf(app.packageManager)
        packages.setInstallSourceInfo(app.packageName, app.packageName, app.packageName)
        packages.setCanRequestPackageInstalls(true)
        val file = File(app.cacheDir, "app.apk").apply { writeText("an app") }
        KueUpdate.prepare(app, file, BuildConfig.VERSION_CODE + 1)
        // The clock starts at nothing in a test, where nothing was ever opened.
        SystemClock.setCurrentTimeMillis(100 * MINUTE)
        KueUpdate.opened()
    }

    /** Minutes until the next look, which is then called off; null when there is to be none. */
    private fun nextLook(): Long? =
        alarms.nextScheduledAlarm?.let { (it.triggerAtMs - SystemClock.elapsedRealtime()) / MINUTE }

    private fun left(fetching: Boolean = false): Long? {
        KueUpdate.left(app, receiver, UpdateJob::class.java, fetching)
        return nextLook()
    }

    private fun look(number: Int = 1, busy: String? = null) = KueUpdate.look(app, receiver, number, { busy }, said::add)

    private fun hasGoneOn() = KueUpdate.waiting(app) == 0

    @Test
    fun itGoesOnAWhileAfterTheAppIsLeft() {
        assertEquals(2L, left())
        look()
        assertTrue(hasGoneOn())
        assertEquals("goes on now, by itself", said.single())
    }

    @Test
    fun notWhenOnlyTheScreenWentOff() {
        left()
        shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(false)
        assertNull("the look asked for before is called off too", left())
        KueUpdate.fetched(app, receiver)
        assertNull("nor when more has come down", nextLook())
    }

    @Test
    fun whatIsStillComingDownIsSeenThrough() {
        KueUpdate.seeThrough(app, UpdateJob::class.java)
        assertTrue("with the app open there is no need", jobs.allPendingJobs.isEmpty())
        left(fetching = false)
        assertTrue("nor with nothing coming", jobs.allPendingJobs.isEmpty())
        left(fetching = true)
        val job = jobs.allPendingJobs.single()
        assertEquals(UpdateJob::class.java.name, job.service.className)
        assertTrue(job.isExpedited)
        @Suppress("DEPRECATION") assertEquals(JobInfo.NETWORK_TYPE_ANY, job.networkType)
        // Begun after the app was left, as when it was only just looking whether there was one.
        jobs.cancelAll()
        KueUpdate.seeThrough(app, UpdateJob::class.java)
        assertEquals(1, jobs.allPendingJobs.size)
    }

    @Test
    fun aNewVersionIsLookedForOnceADay() {
        fun look() = jobs.getPendingJob(KueUpdate.DAILY)
        KueUpdate.daily(app, UpdateJob::class.java)
        val job = look()!!
        assertEquals(24 * 60 * MINUTE, job.intervalMillis)
        assertTrue("kept up through a restart of the phone", job.isPersisted)
        @Suppress("DEPRECATION") assertEquals(JobInfo.NETWORK_TYPE_UNMETERED, job.networkType)
        KueUpdate.byItself(app, false)
        assertNull("stops with the switch", look())
        KueUpdate.daily(app, UpdateJob::class.java)
        assertNull("and isn't begun with it off", look())
        KueUpdate.byItself(app, true)
        shadowOf(app.packageManager).setInstallSourceInfo(app.packageName, "com.example", "com.example")
        KueUpdate.daily(app, UpdateJob::class.java)
        assertNull("nor where an update has to be pressed anyway", look())
    }

    @Test
    fun whatCameDownAfterTheAppWasLeftGoesOnToo() {
        KueUpdate.fetched(app, receiver)
        assertNull("the app is open", nextLook())
        left()
        KueUpdate.fetched(app, receiver)
        assertEquals(2L, nextLook())
    }

    @Test
    fun notWithAnAlarmClockAboutToRing() {
        val clock = app.getSystemService(AlarmManager::class.java)
        val rings = PendingIntent.getBroadcast(app, 9, Intent(app, receiver), PendingIntent.FLAG_IMMUTABLE)
        fun ringIn(minutes: Int) =
            clock.setAlarmClock(
                AlarmManager.AlarmClockInfo(System.currentTimeMillis() + minutes * MINUTE, rings),
                rings,
            )
        ringIn(5)
        look()
        assertEquals("not gone on yet: an alarm is about to ring", said.single())
        ringIn(60)
        look()
        assertTrue(hasGoneOn())
    }

    @Test
    fun longerWhenTheAppItselfOpenedAPage() {
        KueUpdate.opens(Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")))
        assertEquals(15L, left())
        SystemClock.setCurrentTimeMillis(SystemClock.uptimeMillis() + MINUTE)
        KueUpdate.opens(Intent().setClassName("art.kquinn.kuecar", "art.kquinn.kuecar.MainActivity"))
        assertEquals("another Kue app is no errand", 2L, left())
    }

    @Test
    fun switchedOffItWaitsForUpdate() {
        KueUpdate.byItself(app, false)
        assertFalse(KueUpdate.quiet(app))
        repeat(2) { look() }
        assertFalse(hasGoneOn())
        assertEquals("said once", "waits for Update to be pressed: that is switched off in Settings", said.single())
        KueUpdate.byItself(app, true)
        look()
        assertTrue(hasGoneOn())
    }

    @Test
    fun autoUpdateIsOnUntilSwitchedOff() {
        assertTrue(Updates.auto(app))
        KueUpdate.byItself(app, false)
        assertFalse(Updates.auto(app))
        // A TV has its own switch, as updates go on there while it is in standby.
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
        assertTrue(Updates.auto(app))
        Prepared.on(app, false)
        assertFalse(Updates.auto(app))
    }

    /** As after the first time, when the phone's browser put the app on. */
    @Test
    fun putOnBySomethingElseItWaitsForUpdate() {
        shadowOf(app.packageManager).setInstallSourceInfo(app.packageName, "com.example", "com.example")
        look()
        assertFalse(hasGoneOn())
        assertEquals("waits for Update to be pressed: the version running was put on by com.example", said.single())
    }

    @Test
    fun whatIsGoingOnIsNotCutOff() {
        look(busy = "it is recording")
        assertFalse(hasGoneOn())
        assertEquals("not gone on yet: it is recording", said.single())
        app.getSystemService(AudioManager::class.java).mode = AudioManager.MODE_IN_CALL
        look()
        assertFalse(hasGoneOn())
        assertEquals("not gone on yet: a call is on", said.last())
    }

    @Test
    fun laterLooksAreFurtherApartAndEnd() {
        val waits =
            (1..7).map {
                look(it, busy = "it is recording")
                nextLook()
            }
        assertEquals(listOf<Long?>(15, 30, 60, 120, 240, 480, null), waits)
    }

    @Test
    fun aQuestionNobodyAskedForIsTakenBack() {
        val asks =
            Intent()
                .putExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_PENDING_USER_ACTION)
                .putExtra(PackageInstaller.EXTRA_SESSION_ID, 1)
        fun heard() = KueUpdate.heard(UpdateReceiver(), app, asks, { null }, said::add)
        assertFalse("after Update pressed, it is for the app to show", heard())
        assertTrue(KueUpdate.quiet(app))
        asks.putExtra("byItself", true)
        assertTrue(heard())
        assertFalse("not tried again with this version", KueUpdate.quiet(app))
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
        const val MINUTE = 60_000L
    }
}
