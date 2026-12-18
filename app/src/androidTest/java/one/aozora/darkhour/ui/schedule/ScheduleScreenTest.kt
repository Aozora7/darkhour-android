package one.aozora.darkhour.ui.schedule

import androidx.compose.material3.DatePickerDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import one.aozora.darkhour.ui.AppSettingsState
import one.aozora.darkhour.ui.LocalAppSettings
import one.aozora.darkhour.ui.LocalScheduleState
import one.aozora.darkhour.ui.ScheduleState
import one.aozora.darkhour.ui.settings.AppSettings
import one.aozora.darkhour.ui.theme.DarkHourTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

class ScheduleScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun activeDatesAndExclusionsShowOnlyForWeeklyEntries() {
        setScheduleContent(emptyList())

        composeRule.onNodeWithTag("add_schedule_entry").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("schedule_entry_sheet").assertIsDisplayed()
        composeRule.onAllNodesWithText("Active dates").assertCountEquals(0)
        composeRule.onAllNodesWithText("Exclusions").assertCountEquals(0)

        composeRule.onNodeWithText("Weekdays").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Active dates").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Exclusions").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithText("Clear").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onAllNodesWithText("Active dates").assertCountEquals(0)
        composeRule.onAllNodesWithText("Exclusions").assertCountEquals(0)
    }

    @Test
    fun editingWeeklyEntryDisplaysAndClearsBoundsAndExclusions() {
        val initial = ScheduleEntry(
            id = 1L,
            label = "Work",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(17, 0),
            daysOfWeek = ScheduleWeekdays,
            startDate = LocalDate.of(2026, 7, 1),
            endDate = LocalDate.of(2026, 7, 31),
            exclusions = listOf(
                ScheduleDateRange(LocalDate.of(2026, 7, 10), LocalDate.of(2026, 7, 14)),
                ScheduleDateRange(LocalDate.of(2026, 7, 20)),
            ),
        )
        var latestEntries = listOf(initial)
        setScheduleContent(listOf(initial)) { updated ->
            latestEntries = updated
        }

        composeRule.onNodeWithText("2026-07-01 – 2026-07-31 · 2 exclusions").assertIsDisplayed()
        composeRule.onNodeWithText("Work").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("schedule_start_date").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("2026-07-01").assertIsDisplayed()
        composeRule.onNodeWithText("2026-07-31").assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_exclusion_item_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("2026-07-10 – 2026-07-14").assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_exclusion_item_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("2026-07-20").assertIsDisplayed()

        composeRule.onNodeWithTag("schedule_clear_start_date").performScrollTo().performClick()
        composeRule.onNodeWithTag("schedule_remove_exclusion_0").performScrollTo().performClick()
        composeRule.onNodeWithText("Save").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(
                initial.copy(
                    startDate = null,
                    exclusions = listOf(ScheduleDateRange(LocalDate.of(2026, 7, 20))),
                ),
            ),
            latestEntries,
        )
        composeRule.onNodeWithText("Until 2026-07-31 · Except 2026-07-20").assertIsDisplayed()
    }

    @Test
    fun invertedDateBoundsShowErrorAndDisableSave() {
        val initial = ScheduleEntry(
            id = 2L,
            label = "Class",
            startTime = LocalTime.of(10, 0),
            endTime = LocalTime.of(12, 0),
            daysOfWeek = ScheduleWeekdays,
            startDate = LocalDate.of(2026, 7, 5),
            endDate = LocalDate.of(2026, 7, 10),
        )
        setScheduleContent(listOf(initial))

        composeRule.onNodeWithText("Class").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("schedule_start_date").performScrollTo().performClick()
        composeRule.waitForIdle()

        clickPickerDay(LocalDate.of(2026, 7, 20))
        composeRule.onNodeWithText("OK").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("schedule_date_bounds_error")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("End date must be on or after start date.").assertIsDisplayed()
        composeRule.onNodeWithText("Save").performScrollTo().assertIsNotEnabled()

        composeRule.onNodeWithTag("schedule_clear_end_date").performScrollTo().performClick()
        composeRule.waitForIdle()

        composeRule.onAllNodesWithTag("schedule_date_bounds_error").assertCountEquals(0)
        composeRule.onNodeWithText("Save").performScrollTo().assertIsEnabled()
    }

    @Test
    fun exclusionRangePickerAddsSingleDayAndRangeExclusions() {
        val initial = ScheduleEntry(
            id = 3L,
            label = "Shift",
            startTime = LocalTime.of(8, 0),
            endTime = LocalTime.of(16, 0),
            daysOfWeek = ScheduleWeekdays,
            startDate = LocalDate.of(2026, 7, 1),
        )
        var latestEntries = listOf(initial)
        setScheduleContent(listOf(initial)) { updated ->
            latestEntries = updated
        }

        composeRule.onNodeWithText("Shift").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("schedule_add_exclusion").performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Exclude date or range").assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_exclusion_picker_confirm").assertIsNotEnabled()

        clickPickerDay(LocalDate.of(2026, 7, 12))
        composeRule.onNodeWithText("2026-07-12 (single day)").assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_exclusion_picker_confirm")
            .assertIsEnabled()
            .performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("schedule_exclusion_item_0").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("2026-07-12").assertIsDisplayed()

        composeRule.onNodeWithTag("schedule_add_exclusion").performScrollTo().performClick()
        composeRule.waitForIdle()
        clickPickerDay(LocalDate.of(2026, 7, 15))
        clickPickerDay(LocalDate.of(2026, 7, 18))
        composeRule.onNodeWithText("2026-07-15 – 2026-07-18").assertIsDisplayed()
        composeRule.onNodeWithTag("schedule_exclusion_picker_confirm").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("schedule_exclusion_item_1").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Save").performScrollTo().performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(
                ScheduleDateRange(LocalDate.of(2026, 7, 12)),
                ScheduleDateRange(LocalDate.of(2026, 7, 15), LocalDate.of(2026, 7, 18)),
            ),
            latestEntries.single().exclusions,
        )
        composeRule.onNodeWithText("From 2026-07-01 · 2 exclusions").assertIsDisplayed()
    }

    private fun setScheduleContent(
        initialEntries: List<ScheduleEntry>,
        onEntriesSaved: (List<ScheduleEntry>) -> Unit = {},
    ) {
        var entries by mutableStateOf(initialEntries)
        composeRule.setContent {
            DarkHourTheme {
                CompositionLocalProvider(
                    LocalAppSettings provides AppSettingsState(
                        settings = AppSettings(useIsoDateTime = true),
                        onSettingsChange = {},
                    ),
                    LocalScheduleState provides ScheduleState(
                        entries = entries,
                        pendingEditId = null,
                        onEntriesChange = { updated ->
                            entries = updated
                            onEntriesSaved(updated)
                        },
                        onEditConsumed = {},
                        onEditEntry = {},
                    ),
                ) {
                    ScheduleScreen()
                }
            }
        }
    }

    private fun clickPickerDay(date: LocalDate) {
        val formatted = DatePickerDefaults.dateFormatter().formatDate(
            dateMillis = date.toUtcEpochMillis(),
            locale = Locale.getDefault(),
            forContentDescription = true,
        )!!
        composeRule.onNode(hasText(formatted, substring = true) and hasClickAction())
            .performClick()
    }
}
