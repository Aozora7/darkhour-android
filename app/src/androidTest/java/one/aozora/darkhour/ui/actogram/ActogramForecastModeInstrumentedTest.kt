package one.aozora.darkhour.ui.actogram

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.ui.DarkHourApp
import one.aozora.darkhour.ui.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset

class ActogramForecastModeInstrumentedTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun pullDownEntersForecastModeLocksNavigationAndCommitsVisibleDays() {
        var persistedSettings = AppSettings(forecastDays = 2)
        val records = sampleRecords(count = 20)

        composeRule.setContent {
            DarkHourApp(
                records = records,
                initialSettings = persistedSettings,
                onAppSettingsChange = { persistedSettings = it },
                initialDisplayOptions = ActogramDisplayOptions(
                    order = ActogramOrder.NEWEST_FIRST,
                    rowHeightDp = 24f,
                ),
            )
        }

        // Wait for initial async circadian analysis to include the 2 forecast days (> 20 observed).
        composeRule.waitUntil(timeoutMillis = 5_000) {
            actogramVisibleDayCount() > 20
        }
        val initialDays = actogramVisibleDayCount()

        // Pull down past threshold at the top edge to enter forecast mode.
        composeRule.onNodeWithTag("actogram_canvas").performTouchInput {
            swipeDown(
                startY = top + height * 0.2f,
                endY = top + height * 0.85f,
                durationMillis = 450,
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("forecast_mode_bar").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("forecast_mode_bar").assertIsDisplayed()

        // Navigation away from Actogram is disabled while in forecast mode.
        composeRule.onNodeWithTag("destination_stats").assertIsNotEnabled()
        composeRule.onNodeWithTag("destination_settings").assertIsNotEnabled()
        composeRule.onNodeWithTag("destination_actogram").assertIsSelected()

        // Wait for 30-day forecast layout to land (28 extra forecast days beyond initial 2).
        composeRule.waitUntil(timeoutMillis = 5_000) {
            actogramVisibleDayCount() >= initialDays + 28
        }

        // Scroll all the way to the top of the 30-day forecast.
        repeat(4) {
            composeRule.onNodeWithTag("actogram_canvas").performTouchInput {
                swipeDown(
                    startY = top + height * 0.25f,
                    endY = top + height * 0.85f,
                    durationMillis = 250,
                )
            }
            composeRule.waitForIdle()
        }
        composeRule.onNodeWithTag("forecast_mode_commit").assertTextContains("Save 30d")

        // Commit updates persisted forecastDays and exits forecast mode.
        composeRule.onNodeWithTag("forecast_mode_commit").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("forecast_mode_bar").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(30, persistedSettings.forecastDays)

        // Navigation is re-enabled after exiting forecast mode.
        composeRule.onNodeWithTag("destination_settings").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("destination_settings").assertIsSelected()
    }

    @Test
    fun backPressCancelsForecastModeAndRestoresSettingsForecastDays() {
        var persistedSettings = AppSettings(forecastDays = 2)
        val records = sampleRecords(count = 20)

        composeRule.setContent {
            DarkHourApp(
                records = records,
                initialSettings = persistedSettings,
                onAppSettingsChange = { persistedSettings = it },
                initialDisplayOptions = ActogramDisplayOptions(
                    order = ActogramOrder.NEWEST_FIRST,
                    rowHeightDp = 24f,
                ),
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            actogramVisibleDayCount() > 20
        }
        val initialDays = actogramVisibleDayCount()

        composeRule.onNodeWithTag("actogram_canvas").performTouchInput {
            swipeDown(
                startY = top + height * 0.2f,
                endY = top + height * 0.85f,
                durationMillis = 450,
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("forecast_mode_bar").fetchSemanticsNodes().isNotEmpty()
        }

        // System back cancels forecast mode without modifying persisted forecastDays.
        composeRule.runOnUiThread {
            composeRule.activity.onBackPressedDispatcher.onBackPressed()
        }
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("forecast_mode_bar").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(2, persistedSettings.forecastDays)
        composeRule.waitUntil(timeoutMillis = 5_000) {
            actogramVisibleDayCount() == initialDays
        }
    }

    @Test
    fun pullUpAtBottomEntersForecastModeInOldestFirstAndCancelExits() {
        var persistedSettings = AppSettings(forecastDays = 2)
        val records = sampleRecords(count = 20)

        composeRule.setContent {
            DarkHourApp(
                records = records,
                initialSettings = persistedSettings,
                onAppSettingsChange = { persistedSettings = it },
                initialDisplayOptions = ActogramDisplayOptions(
                    order = ActogramOrder.OLDEST_FIRST,
                    rowHeightDp = 24f,
                ),
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            actogramVisibleDayCount() > 20
        }

        // Pull up at the bottom edge in oldest-first order.
        composeRule.onNodeWithTag("actogram_canvas").performTouchInput {
            swipeUp(
                startY = top + height * 0.8f,
                endY = top + height * 0.15f,
                durationMillis = 450,
            )
        }

        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("forecast_mode_bar").fetchSemanticsNodes().isNotEmpty()
        }

        composeRule.onNodeWithTag("forecast_mode_cancel").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("forecast_mode_bar").fetchSemanticsNodes().isEmpty()
        }
        assertEquals(2, persistedSettings.forecastDays)
    }

    @Test
    fun emptyHistoryDoesNotEnterForecastModeOnPull() {
        composeRule.setContent {
            DarkHourApp(
                records = emptyList(),
                initialSettings = AppSettings(forecastDays = 2),
            )
        }
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("actogram_canvas").performTouchInput {
            swipeDown(
                startY = top + height * 0.2f,
                endY = top + height * 0.85f,
                durationMillis = 450,
            )
        }
        composeRule.waitForIdle()

        assertTrue(
            composeRule.onAllNodesWithTag("forecast_mode_bar").fetchSemanticsNodes().isEmpty(),
        )
    }

    private fun actogramVisibleDayCount(): Int {
        val description = composeRule.onNodeWithTag("actogram_canvas")
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.ContentDescription)
            ?.joinToString(" ")
            .orEmpty()
        return Regex("""showing (\d+) day""").find(description)?.groupValues?.get(1)?.toIntOrNull()
            ?: 0
    }

    private fun sampleRecords(count: Int): List<SleepRecord> {
        val startDate = LocalDate.of(2026, 6, 1)
        return (0 until count).map { index ->
            val date = startDate.plusDays(index.toLong())
            val start = date.atTime(1, 0).toInstant(ZoneOffset.UTC)
            val end = start.plus(Duration.ofHours(8))
            SleepRecord(
                logId = index.toLong() + 1L,
                dateOfSleep = date,
                startTime = start,
                endTime = end,
                durationMs = Duration.ofHours(8).toMillis(),
                durationHours = 8.0,
                efficiency = 90,
                minutesAsleep = 440,
                minutesAwake = 40,
                isMainSleep = true,
                sleepScore = 0.85,
                startZoneOffset = ZoneOffset.UTC,
                endZoneOffset = ZoneOffset.UTC,
            )
        }
    }
}
