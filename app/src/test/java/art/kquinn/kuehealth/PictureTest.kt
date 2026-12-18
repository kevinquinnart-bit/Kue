package art.kquinn.kuehealth
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.*

abstract class Shots {
    val t: LocalDate = LocalDate.now()
    val z: ZoneId = ZoneId.systemDefault()
    fun at(d: LocalDate, h: Int, m: Int = 0): Instant = d.atTime(h, m).atZone(z).toInstant()
    val walk = listOf(7 to 600L, 8 to 1500L, 9 to 300L, 12 to 900L, 13 to 450L, 17 to 1800L)
    fun day(back: Long, k: Double): Day {
        val d = t.minusDays(back); val p = ArrayList<Piece>()
        for ((h, n) in walk) { val c = (n * k).toLong(); p += Piece("phone", at(d, h), at(d, h, 59), c); p += Piece("VeryFit", at(d, h), at(d, h, 59), (c * 1.04).toLong()) }
        val s = Consensus.settle(p, d, z); return Day(d, s.total, s.total * 0.72, s.parts, s.phoneAdded, s.hours, s.by, 12)
    }
    val month = (29L downTo 0L).map { day(it, 0.25 + (it * 7 % 10) / 25.0) }
    val nights = (0L..20L).map { b -> val m = 330 + b * 13 % 60; Night(t.minusDays(b), at(t.minusDays(b + 1), 22 + (b % 2).toInt(), 20), at(t.minusDays(b), 5, 35), m, m / 5, m / 2, m - m / 5 - m / 2, 22) }
    fun n(b: Long, h: Int = 12) = at(t.minusDays(b), h).toEpochMilli()
    fun load() {
        Health.state = "ok"; Health.phone = "on"; Health.notAllowed = 0
        Health.reading = Reading(month.takeLast(7), nights.take(7), Heart(52, 74, 121, 62, 60L to Instant.now()), setOf("phone", "VeryFit"), setOf("VeryFit"), setOf("VeryFit"), Instant.now(), "VeryFit" to Instant.now())
        Health.month = Month(mapOf(
            Measure.CALORIES to (9L downTo 0L).map { Point(n(it), 140.0 + it * 31 % 200, 0.0, "VeryFit") },
            Measure.RESTING to (9L downTo 0L).map { Point(n(it), 61.0 + it % 3, 0.0, "VeryFit") },
            Measure.ACTIVE to month.map { Point(at(it.date, 12).toEpochMilli(), Readings.activeHours(it).toDouble(), 0.0, "VeryFit") },
            Measure.OXYGEN to listOf(Point(n(6), 97.0, 0.0, "VeryFit"), Point(n(1), 96.0, 0.0, "VeryFit"))), month, nights)
        Mine.change { Kept(born = "1970-03-04", height = 178.0, bed = "22:45",
            entries = listOf(Entry("1", "PRESSURE", n(9), 138.0, 86.0), Entry("2", "PRESSURE", n(5), 131.0, 84.0), Entry("3", "PRESSURE", n(1), 128.0, 82.0), Entry("4", "WATER", System.currentTimeMillis() - 1000, 500.0), Entry("5", "MOOD", n(1), 4.0), Entry("6", "WEIGHT", n(2), 84.2)),
            appointments = listOf(Appointment("a", "Blood test", t.plusDays(3).toString() + "T09:30", "The surgery")),
            medicines = listOf(Medicine("m", "Test tablet", "1 tablet", listOf("08:00", "20:00"))), taken = listOf("m|$t|08:00"),
            results = listOf(TestResult("r1", "Cholesterol", 5.9, "mmol/L", null, 5.0, t.minusDays(200).toString()), TestResult("r2", "Cholesterol", 5.2, "mmol/L", null, 5.0, t.minusDays(20).toString()), TestResult("r3", "HbA1c", 38.0, "mmol/mol", 20.0, 41.0, t.minusDays(20).toString())),
            goalWeight = 80.0, ages = (0L..12L).associate { t.minusDays(12 - it).toString() to 3.0 - it * 0.1 }) }
    }
    fun shot(name: String, screen: @androidx.compose.runtime.Composable () -> Unit) {
        val a = Robolectric.buildActivity(MainActivity::class.java).create().start().resume().visible().get()
        load()
        a.setContent { Box(Modifier.fillMaxSize().background(K.Page)) { screen() } }
        repeat(45) { if (it == 5) load(); shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(60)); Thread.sleep(5) }
        val v = a.window.decorView
        v.measure(android.view.View.MeasureSpec.makeMeasureSpec(1179, 1 shl 30), android.view.View.MeasureSpec.makeMeasureSpec(4200, 1 shl 30)); v.layout(0, 0, 1179, 4200)
        val b = Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888)
        v.draw(Canvas(b))
        File("build/shots").mkdirs()
        File("build/shots/$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class TapTest : Shots() {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun tab(w: String) { rule.onNode(hasText(w) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick(); rule.waitForIdle() }
    private fun back() { rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun see(w: String) {
        val all = runCatching { rule.onAllNodes(hasText("", substring = true)).fetchSemanticsNodes().flatMap { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().map { it.text } } }
        println("SEE " + w + " finishing=" + rule.activity.isFinishing + " :: " + all.getOrElse { listOf(it.toString()) }.take(14).joinToString(" | "))
    }
    @Test fun addingThings() {
        rule.runOnUiThread { load(); Mine.change { Kept() } }
        rule.waitForIdle()
        tab("Record")
        // An appointment needs a day: says so, saves nothing.
        rule.onNodeWithText("Add an appointment").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Dentist").performClick()
        rule.onNodeWithText("Save").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Choose the day.").assertExists()
        back()
        // A result typed in shows in the list with its range.
        rule.onNodeWithText("Add a test result").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Cholesterol", substring = false, useUnmergedTree = false).let { }
        rule.onNodeWithContentDescription("Test").performTextInput("Cholesterol")
        rule.onNodeWithContentDescription("Result").performTextInput("5.6")
        rule.onNodeWithContentDescription("To").performTextInput("5")
        rule.onNodeWithText("Save").performScrollTo().performClick(); rule.waitForIdle()
        assert(Mine.kept.results.single().let { it.value == 5.6 && it.high == 5.0 && it.low == null })
        rule.onNodeWithText("Above the range", substring = true).assertExists()
        // Open it, add another from there, and Back goes back one page at a time.
        rule.onNodeWithText("Cholesterol").performClick(); rule.waitForIdle()
        rule.onNodeWithText("EVERY RESULT").assertExists()
        rule.onNodeWithText("Add another").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Add a test result").assertExists()
        back(); rule.onNodeWithText("EVERY RESULT").assertExists(); back()
        // A medicine with no times.
        rule.onNodeWithText("Add a medicine").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Name").performTextInput("Test tablet")
        rule.onNodeWithText("Save").performScrollTo().performClick(); rule.waitForIdle()
        assert(Mine.kept.medicines.single().name == "Test tablet")
        // Readings: pressure the wrong way round is stopped, the right way is kept.
        tab("Readings")
        rule.onNodeWithText("Blood pressure").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Higher number").performTextInput("82")
        rule.onNodeWithContentDescription("Lower number").performTextInput("128")
        rule.onNodeWithText("Save").performClick(); rule.waitForIdle()
        assert(Mine.kept.entries.isEmpty())
        rule.onNodeWithText("Put the higher number first", substring = true).assertExists()
        rule.onNodeWithContentDescription("Higher number").performTextReplacement("128")
        rule.onNodeWithContentDescription("Lower number").performTextReplacement("82")
        rule.onNodeWithText("Save").performClick(); rule.waitForIdle()
        assert(Mine.kept.entries.single().let { it.a == 128.0 && it.b == 82.0 })
        rule.onAllNodesWithText("128/82", substring = true).onFirst().assertExists()
        back()
        rule.onNodeWithText("Mood and stress").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithText("Calm").performClick(); rule.waitForIdle()
        assert(Mine.kept.entries.last().a == 4.0)
        back()
        for (w in listOf("Body age", "Steps", "Sleep", "Heart rate", "Calories", "Exercise", "Active hours", "Resting heart rate", "Blood oxygen", "Blood sugar", "Water", "Weight", "Heart rate variability", "VO2 max")) {
            see("BEFORE " + w)
            rule.onAllNodesWithText(w).onFirst().performScrollTo().performClick(); rule.mainClock.advanceTimeBy(1500)
            see("OPENED " + w)
            back()
        }
        rule.onNodeWithText("PLANS").assertExists()
        // Two quick taps on a glass of water are two glasses.
        rule.onNodeWithText("Water").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithText("+ Glass 300 ml").performClick(); rule.onNodeWithText("+ Glass 300 ml").performClick(); rule.waitForIdle()
        assert(Mine.kept.entries.count { it.kind == "WATER" } == 2)
    }
}

abstract class WomenShots : Shots() {
    private val began = listOf(141L, 113L, 83L, 56L, 27L)
    fun put(w: Women, unit: String = "st") { load(); val c = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>(); Units.country = "GB"; Units.chooseWeight(c, unit); Units.chooseMiles(c, true); Mine.change { it.copy(women = w) } }
    val regular get() = Women(periods = began.mapIndexed { i, b -> Period("p$i", t.minusDays(b).toString(), t.minusDays(b - 4).toString()) },
        days = mapOf(t.minusDays(27).toString() to DayNote(4, listOf("Cramps", "Tired")), t.minusDays(26).toString() to DayNote(3, listOf("Cramps")), t.minusDays(2).toString() to DayNote(0, listOf("Low mood", "Headache")), t.toString() to DayNote(0, listOf("Headache"))))
    fun women(name: String, w: Women) = shot(name) { androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { if (Mine.kept.women != w) put(w); kotlinx.coroutines.delay(50) } }; WomenPage.Show({}, {}) }
}
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class PicPeriodsTest : WomenShots() { @Test fun go() = women("w-periods", regular) }
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class PicPregnancyTest : WomenShots() { @Test fun go() = women("w-pregnancy", Women("pregnancy", due = t.plusDays(152).toString())) }
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class PicMenopauseTest : WomenShots() { @Test fun go() = women("w-menopause", Women("menopause", listOf(Period("a", t.minusDays(560).toString(), t.minusDays(556).toString())), mapOf(t.minusDays(3).toString() to DayNote(1, listOf("Hot flushes")), t.minusDays(1).toString() to DayNote(0, listOf("Hot flushes", "Night sweats", "Brain fog"))))) }
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class PicListTest : WomenShots() { @Test fun go() = shot("w-readings") { androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); put(regular) }; ReadingsTab.Show({}, {}) } }
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class PicPlansTest : WomenShots() { @Test fun go() = shot("w-plans") { androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); put(regular) }; PlansPage.Show {} } }

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class WomenTapTest : WomenShots() {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun tap(w: String) { rule.onAllNodesWithText(w).onFirst().performScrollTo().performClick(); rule.waitForIdle() }
    private fun back() { rule.waitForIdle(); rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle() }
    private fun tab(w: String) { rule.onNode(hasText(w) and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick(); rule.waitForIdle() }
    @Test fun everyStage() {
        rule.runOnUiThread { put(Women()) }
        rule.waitForIdle(); tab("Readings"); tap("Women's health")
        // Today starts a period, with how it felt; tapped twice, a feeling comes off again.
        tap("My period started this day")
        assert(Mine.kept.women.periods.single().let { it.start == t.toString() && it.end == "" })
        rule.onNodeWithText("Period, day 1").assertExists()
        tap("Heavy"); tap("Cramps"); tap("Tired"); tap("Tired")
        assert(Mine.kept.women.days[t.toString()] == DayNote(4, listOf("Cramps"))) { Mine.kept.women.days.toString() }
        // The month before, the same day: a second period, finished at its usual length, and a cycle known.
        rule.onNodeWithText("Period, day 1").performScrollTo()
        rule.onNode(SemanticsMatcher("month before") { n -> n.config.getOrNull(androidx.compose.ui.semantics.SemanticsActions.OnClick)?.label == "The month before" }).performClick(); rule.waitForIdle()
        val old = t.minusMonths(1)
        rule.onNodeWithContentDescription(Records.shortDay(old, t)).performClick(); rule.waitForIdle()
        tap("My period started this day")
        assert(Mine.kept.women.periods.map { it.start } == listOf(old.toString(), t.toString())) { Mine.kept.women.periods.toString() }
        assert(Cycle.next(Mine.kept.women.periods)!!.known)
        tap("Take this period off"); assert(Mine.kept.women.periods.size == 1)
        // Pregnancy from the period noted; body age and weight goals pause; stopping goes back.
        tap("Pregnancy"); rule.onNode(hasText("Use the one noted here", substring = true)).performScrollTo().performClick(); rule.waitForIdle()
        assert(Mine.kept.women.due == t.plusDays(280).toString())
        rule.onNodeWithText("0 weeks").assertExists(); rule.onNode(hasText("First trimester", substring = true)).assertExists()
        back(); rule.onNodeWithText("Paused while you're pregnant").assertExists()
        tap("Women's health"); tap("Add an appointment"); rule.onNodeWithText("Midwife").assertExists(); back()
        tap("Stop following this pregnancy"); assert(Mine.kept.women.let { it.stage == "periods" && it.due == "" })
        // Menopause: its own list of feelings.
        tap("Menopause"); tap("Hot flushes"); assert("Hot flushes" in Mine.kept.women.days[t.toString()]!!.signs)
        // Hidden with one tap, and its row goes.
        tap("Not for me: hide this page"); assert(!Mine.women)
        rule.onNodeWithText("Women's health").assertDoesNotExist()
        // Weight typed in stones and pounds is kept in kilograms.
        tap("Weight"); rule.onNodeWithContentDescription("Stones").performTextInput("12"); rule.onNodeWithContentDescription("Pounds").performTextInput("5"); tap("Save")
        assert(Math.abs(Mine.kept.entries.last().a - 78.47) < 0.01) { Mine.kept.entries.last().toString() }
        rule.onAllNodesWithText("12 st 5 lb", substring = true).onFirst().assertExists()
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1400dp-xxhdpi")
class PicWeightTest : WomenShots() { @Test fun go() = shot("w-weight") { androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); put(regular) }; OnePage.Show(Measure.WEIGHT) {} } }
