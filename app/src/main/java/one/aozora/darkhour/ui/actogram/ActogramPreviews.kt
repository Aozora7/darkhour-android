package one.aozora.darkhour.ui.actogram

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.core.circadian.CircadianConfidence
import one.aozora.darkhour.core.circadian.CircadianDay
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.core.model.SleepStageInterval
import one.aozora.darkhour.core.model.SleepStageLevel
import one.aozora.darkhour.core.model.SleepStages
import one.aozora.darkhour.data.SleepRecordDisplayMetadata
import one.aozora.darkhour.data.SleepRecordingMethod
import one.aozora.darkhour.ui.schedule.ScheduleEntry
import one.aozora.darkhour.ui.settings.DEFAULT_DAY_HIGHLIGHT_COLOR
import one.aozora.darkhour.ui.settings.DayOfWeekHighlightMode
import one.aozora.darkhour.ui.settings.DayOfWeekHighlightSettings
import one.aozora.darkhour.ui.theme.DarkHourTheme
import one.aozora.darkhour.ui.theme.LightDarkPreviews
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

@LightDarkPreviews
@Composable
private fun ActogramCanvasPreview() {
    val records = previewSleepRecords()
    val circadianDays = previewCircadianDays(records)
    val schedules = listOf(
        ScheduleEntry(
            id = 1L,
            label = "Work",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(17, 0),
            daysOfWeek = setOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
            ),
            color = 0xFF38BDF8L,
            enabled = true,
        ),
    )
    val layout = ActogramLayoutEngine.build(
        records = records,
        circadianDays = circadianDays,
        scheduleEntries = schedules,
        rowHours = 24.0,
        minimumRows = 14,
        referenceDate = LocalDate.of(2026, 6, 20),
    )

    DarkHourTheme {
        Surface {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
            ) {
                ActogramCanvas(
                    layout = layout,
                    options = ActogramDisplayOptions(
                        rowHeightDp = 24f,
                        order = ActogramOrder.NEWEST_FIRST,
                    ),
                    useIsoDateTime = false,
                    selection = null,
                    onSelectionChange = {},
                    onRowHeightChange = {},
                    onTransformingChange = {},
                    reservedLeftAxisWidth = 40.dp,
                    currentTime = Instant.parse("2026-06-16T14:30:00Z"),
                    currentZone = ZoneOffset.UTC,
                )
            }
        }
    }
}

@LightDarkPreviews
@Composable
private fun ActogramDoublePlotPreview() {
    val records = previewSleepRecords()
    val circadianDays = previewCircadianDays(records)
    val schedules = listOf(
        ScheduleEntry(
            id = 1L,
            label = "Work",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(17, 0),
            daysOfWeek = setOf(
                DayOfWeek.MONDAY,
                DayOfWeek.TUESDAY,
                DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY,
                DayOfWeek.FRIDAY,
            ),
            color = 0xFF38BDF8L,
            enabled = true,
        ),
    )
    val layout = ActogramLayoutEngine.build(
        records = records,
        circadianDays = circadianDays,
        scheduleEntries = schedules,
        rowHours = 24.0,
        minimumRows = 14,
        referenceDate = LocalDate.of(2026, 6, 20),
    )

    DarkHourTheme {
        Surface {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
            ) {
                ActogramCanvas(
                    layout = layout,
                    options = ActogramDisplayOptions(
                        rowHeightDp = 24f,
                        doublePlot = true,
                        order = ActogramOrder.NEWEST_FIRST,
                    ),
                    useIsoDateTime = false,
                    selection = null,
                    onSelectionChange = {},
                    onRowHeightChange = {},
                    onTransformingChange = {},
                    reservedLeftAxisWidth = 40.dp,
                    currentTime = Instant.parse("2026-06-16T14:30:00Z"),
                    currentZone = ZoneOffset.UTC,
                )
            }
        }
    }
}

@LightDarkPreviews
@Composable
private fun ActogramCustomDayHighlightsPreview() {
    val records = previewSleepRecords()
    val circadianDays = previewCircadianDays(records)
    val layout = ActogramLayoutEngine.build(
        records = records,
        circadianDays = circadianDays,
        rowHours = 24.0,
        minimumRows = 14,
        referenceDate = LocalDate.of(2026, 6, 20),
    )
    val dayHighlights = DayOfWeekHighlightSettings(
        mode = DayOfWeekHighlightMode.CUSTOM,
        customColors = mapOf(
            DayOfWeek.MONDAY to 0xFF3FA9F5L,
            DayOfWeek.WEDNESDAY to 0xFF3FA9F5L,
            DayOfWeek.THURSDAY to 0xFFB794FFL,
            DayOfWeek.FRIDAY to 0xFF3FA9F5L,
            DayOfWeek.SATURDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
            DayOfWeek.SUNDAY to DEFAULT_DAY_HIGHLIGHT_COLOR,
        ),
    )

    DarkHourTheme {
        Surface {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
            ) {
                ActogramCanvas(
                    layout = layout,
                    options = ActogramDisplayOptions(
                        rowHeightDp = 24f,
                        order = ActogramOrder.NEWEST_FIRST,
                    ),
                    useIsoDateTime = false,
                    selection = null,
                    onSelectionChange = {},
                    onRowHeightChange = {},
                    onTransformingChange = {},
                    reservedLeftAxisWidth = 40.dp,
                    currentTime = Instant.parse("2026-06-16T14:30:00Z"),
                    currentZone = ZoneOffset.UTC,
                    dayHighlights = dayHighlights,
                )
            }
        }
    }
}

@LightDarkPreviews
@Composable
private fun ActogramDetailsSleepPreview() {
    val start = Instant.parse("2026-06-15T01:20:00Z")
    val end = start.plus(Duration.ofHours(7).plusMinutes(45))
    val selection = ActogramSelection.Sleep(
        logId = 101L,
        startTime = start,
        endTime = end,
        startZoneOffset = ZoneOffset.UTC,
        endZoneOffset = ZoneOffset.UTC,
        sleepScore = 0.84,
        stages = SleepStages(
            deep = 92,
            light = 238,
            rem = 104,
            wake = 31,
        ),
        isMainSleep = true,
    )
    val metadata = SleepRecordDisplayMetadata(
        sourceName = "Fitbit",
        sourceDevice = "Google Pixel Watch 3",
        recordingMethod = SleepRecordingMethod.AUTOMATIC,
    )

    DarkHourTheme {
        Surface {
            ActogramDetailsPanel(
                selection = selection,
                sleepMetadata = metadata,
                useIsoDateTime = false,
                onEditScheduleEntry = {},
                onDismiss = {},
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@LightDarkPreviews
@Composable
private fun ActogramDetailsCircadianPreview() {
    val selection = ActogramSelection.Circadian(
        date = LocalDate.of(2026, 6, 18),
        startTime = Instant.parse("2026-06-18T03:45:00Z"),
        endTime = Instant.parse("2026-06-18T11:30:00Z"),
        zoneOffset = ZoneOffset.UTC,
        confidence = 0.82,
        isForecast = true,
    )

    DarkHourTheme {
        Surface {
            ActogramDetailsPanel(
                selection = selection,
                useIsoDateTime = false,
                onEditScheduleEntry = {},
                onDismiss = {},
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@LightDarkPreviews
@Composable
private fun ActogramForecastModeControlsPreview() {
    DarkHourTheme {
        Surface {
            androidx.compose.foundation.layout.Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
            ) {
                ActogramPullToForecastIndicator(
                    progress = 0.65f,
                    isThresholdReached = false,
                )
                ActogramPullToForecastIndicator(
                    progress = 1f,
                    isThresholdReached = true,
                )
                ActogramForecastModeBar(
                    visibleForecastDays = 14,
                    onCancel = {},
                    onCommit = {},
                )
            }
        }
    }
}

private fun previewSleepRecords(): List<SleepRecord> {
    val startDate = LocalDate.of(2026, 6, 1)
    return (0 until 15).map { dayIndex ->
        val date = startDate.plusDays(dayIndex.toLong())
        val shiftMinutes = dayIndex * 38L
        val start = date.atStartOfDay().toInstant(ZoneOffset.UTC)
            .plus(Duration.ofMinutes(shiftMinutes))
        val duration = Duration.ofHours(7).plusMinutes(40)
        val end = start.plus(duration)
        SleepRecord(
            logId = dayIndex.toLong() + 1L,
            dateOfSleep = date,
            startTime = start,
            endTime = end,
            durationMs = duration.toMillis(),
            durationHours = duration.toMinutes() / 60.0,
            efficiency = 91,
            minutesAsleep = 420,
            minutesAwake = 40,
            isMainSleep = true,
            sleepScore = 0.82 + (dayIndex % 4) * 0.03,
            stages = SleepStages(
                deep = 85,
                light = 225,
                rem = 110,
                wake = 40,
            ),
            stageData = listOf(
                SleepStageInterval(start, SleepStageLevel.LIGHT, 45 * 60),
                SleepStageInterval(start.plus(Duration.ofMinutes(45)), SleepStageLevel.DEEP, 85 * 60),
                SleepStageInterval(start.plus(Duration.ofMinutes(130)), SleepStageLevel.LIGHT, 150 * 60),
                SleepStageInterval(start.plus(Duration.ofMinutes(280)), SleepStageLevel.REM, 110 * 60),
                SleepStageInterval(start.plus(Duration.ofMinutes(390)), SleepStageLevel.WAKE, 40 * 60),
                SleepStageInterval(start.plus(Duration.ofMinutes(430)), SleepStageLevel.LIGHT, 30 * 60),
            ),
            startZoneOffset = ZoneOffset.UTC,
            endZoneOffset = ZoneOffset.UTC,
        )
    }
}

private fun previewCircadianDays(records: List<SleepRecord>): List<CircadianDay> {
    val startDate = LocalDate.of(2026, 6, 1)
    return (0 until 20).map { dayIndex ->
        val date = startDate.plusDays(dayIndex.toLong())
        val isForecast = dayIndex >= records.size
        val onsetHour = ((dayIndex * 38.0) / 60.0) % 24.0
        val offsetHour = (onsetHour + 7.7) % 24.0
        val confidenceScore = if (isForecast) {
            (0.84 - (dayIndex - records.size) * 0.08).coerceAtLeast(0.45)
        } else {
            0.88
        }
        CircadianDay(
            date = date,
            nightStartHour = onsetHour,
            nightEndHour = offsetHour,
            confidenceScore = confidenceScore,
            overlayConfidence = confidenceScore,
            confidence = if (confidenceScore >= 0.7) CircadianConfidence.HIGH else CircadianConfidence.MEDIUM,
            localTau = 24.63,
            localDrift = 0.63,
            anchorSleep = records.getOrNull(dayIndex),
            isForecast = isForecast,
            isGap = false,
        )
    }
}
