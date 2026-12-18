package art.kquinn.kuehealth
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w393dp-h1200dp-xxhdpi")
class TapTest : Shots() {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun day(back: Long) = days[(6 - back).toInt()]
    @Test fun tapsAndSwipes() {
        rule.runOnUiThread { Health.state = "ok"; Health.phone = "on"; Health.reading = reading(false) }
        rule.waitForIdle()
        // A steps bar opens that day.
        val thu = day(1)
        rule.onNodeWithContentDescription(Sums.dayName(thu.date) + ", " + Sums.count(thu.steps) + " steps").performClick()
        rule.waitForIdle()
        rule.onNodeWithText("WHO COUNTED").assertIsDisplayed()
        rule.onNodeWithText(Sums.count(thu.steps)).assertExists()
        // An hour says who counted it.
        rule.onNodeWithContentDescription("8 am to 9 am", substring = true).performClick(); rule.waitForIdle()
        rule.onNodeWithText("8 am to 9 am", substring = true).assertExists()
        rule.onNodeWithText("Counted by this phone").assertExists()
        // Swipe right: the day before.
        rule.onNodeWithText("WHO COUNTED").performTouchInput { down(centerLeft); moveBy(androidx.compose.ui.geometry.Offset(150f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(250f, 0f)); up() }
        rule.waitForIdle()
        rule.onAllNodesWithText(Sums.count(day(2).steps)).onFirst().assertExists()
        // Tabs.
        rule.onNode(hasText("Sleep") and hasClickAction() and SemanticsMatcher.expectValue(androidx.compose.ui.semantics.SemanticsProperties.Role, androidx.compose.ui.semantics.Role.Tab)).performClick(); rule.waitForIdle()
        rule.onNodeWithText("HOW YOU SLEPT").assertIsDisplayed()
        // Back to the front page.
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }; rule.waitForIdle()
        rule.onNodeWithText("HOW YOU SLEPT").assertDoesNotExist()
        // A sleep bar opens the night.
        val n = reading(false).nights.first { it.date == t.minusDays(1) }
        rule.onNodeWithContentDescription(Sums.dayName(n.date) + ", " + Sums.hours(n.asleep) + " asleep").performClick(); rule.waitForIdle()
        rule.onNodeWithText("HOW YOU SLEPT").assertIsDisplayed()
        // Pull the header down: back.
        rule.onNodeWithText(n.date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM", java.util.Locale.UK))).performTouchInput { swipeDown(startY = 0f, endY = 900f) }
        rule.waitForIdle()
        rule.onNodeWithText("HOW YOU SLEPT").assertDoesNotExist()
        rule.onNodeWithText("Tap a day to see it in full").assertExists()
    }
}
