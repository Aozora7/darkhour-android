package one.aozora.darkhour.ui.stats

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.core.periodogram.PeriodogramPoint
import one.aozora.darkhour.core.periodogram.PeriodogramResult
import one.aozora.darkhour.ui.settings.PeriodogramRangeSelection
import one.aozora.darkhour.ui.theme.DarkHourTheme
import one.aozora.darkhour.ui.theme.LightDarkPreviews
import java.time.YearMonth
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp

@LightDarkPreviews
@Composable
private fun PeriodogramChartPreview() {
    val points = (220..270).map { tenth ->
        val period = tenth / 10.0
        val peak = 0.72 * exp(-((period - 24.6) * (period - 24.6)) / 0.14)
        val secondary = 0.24 * exp(-((period - 24.0) * (period - 24.0)) / 0.08)
        PeriodogramPoint(period = period, power = 0.04 + peak + secondary)
    }
    val result = PeriodogramResult(
        points = points,
        trimmedPoints = points,
        peakPeriod = 24.6,
        peakPower = 0.76,
        significanceThreshold = 0.22,
        power24h = 0.30,
    )

    DarkHourTheme {
        Surface {
            PeriodogramChart(
                result = result,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .padding(16.dp),
            )
        }
    }
}

@LightDarkPreviews
@Composable
private fun TauYearChartPreview() {
    val series = listOf(2024, 2025, 2026).mapIndexed { yearIndex, year ->
        val baseTau = 24.45 + yearIndex * 0.08
        YearlyTauSeries(
            year = year,
            points = (1..365 step 10).map { day ->
                val seasonal = 0.18 * cos(2.0 * PI * (day - 172) / 365.0)
                YearlyTauPoint(
                    dayOfYear = day,
                    tauHours = baseTau + seasonal,
                    confidence = 0.85,
                )
            },
        )
    }

    DarkHourTheme {
        Surface {
            TauYearChart(
                series = series,
                colorYearRange = 2024..2026,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
                    .padding(16.dp),
            )
        }
    }
}

@LightDarkPreviews
@Composable
private fun PeriodogramRangeControlPreview() {
    DarkHourTheme {
        Surface {
            PeriodogramRangeControl(
                selection = PeriodogramRangeSelection(
                    newestMonth = YearMonth.of(2026, 6),
                    oldestMonth = YearMonth.of(2024, 9),
                ),
                bounds = PeriodogramMonthBounds(
                    newest = YearMonth.of(2026, 12),
                    oldest = YearMonth.of(2023, 6),
                ),
                useIsoDateTime = false,
                onSelectionChange = {},
                onDraggingChange = {},
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }
    }
}

@LightDarkPreviews
@Composable
private fun WeekdaySleepChartPreview() {
    val breakdown = SleepDurationBreakdown(
        buckets = listOf(
            SleepDurationBucket("Mon", "Monday", 239, 7.37, 6.17, 1.20, 8.05, 1.05, 1.18, 3.94),
            SleepDurationBucket("Tue", "Tuesday", 239, 7.44, 5.75, 1.68, 8.15, 1.07, 1.17, 3.51),
            SleepDurationBucket("Wed", "Wednesday", 239, 7.25, 5.83, 1.42, 7.90, 1.11, 1.22, 3.50),
            SleepDurationBucket("Thu", "Thursday", 239, 7.15, 5.58, 1.57, 7.82, 1.11, 1.26, 3.21),
            SleepDurationBucket("Fri", "Friday", 240, 7.59, 6.35, 1.23, 8.20, 1.14, 1.31, 3.90),
            SleepDurationBucket("Sat", "Saturday", 240, 8.97, 7.98, 0.98, 9.65, 1.27, 1.46, 5.25),
            SleepDurationBucket("Sun", "Sunday", 239, 8.37, 7.45, 0.92, 9.05, 1.27, 1.47, 4.71),
        ),
        overallMeanHours = 7.73,
        hasNaps = true,
        hasStages = true,
    )

    DarkHourTheme {
        Surface {
            WeekdaySleepChartSection(
                breakdown = breakdown,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}

@LightDarkPreviews
@Composable
private fun MonthlySleepChartPreview() {
    val monthlyHours = listOf(
        "Jan" to 8.14, "Feb" to 7.57, "Mar" to 7.90, "Apr" to 7.97,
        "May" to 7.47, "Jun" to 7.57, "Jul" to 7.37, "Aug" to 7.73,
        "Sep" to 7.74, "Oct" to 7.63, "Nov" to 7.82, "Dec" to 8.03,
    )
    val breakdown = SleepDurationBreakdown(
        buckets = monthlyHours.map { entry ->
            val short = entry.first
            val hours = entry.second
            val main = hours - 1.1
            SleepDurationBucket(
                label = short,
                fullLabel = short,
                dayCount = 140,
                totalSleepHours = hours,
                mainSleepHours = main,
                napHours = 1.1,
                timeInBedHours = hours + 0.65,
                deepHours = main * 0.17,
                remHours = main * 0.19,
                lightHours = main * 0.64,
            )
        },
        overallMeanHours = 7.73,
        hasNaps = true,
        hasStages = true,
    )

    DarkHourTheme {
        Surface {
            MonthlySleepChartSection(
                breakdown = breakdown,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}

@LightDarkPreviews
@Composable
private fun HourlySleepProfilePreview() {
    val wd = listOf(37, 39, 41, 45, 50, 52, 53, 52, 40, 23, 17, 13, 12, 12, 13, 16, 20, 26, 37, 43, 43, 40, 37, 35)
    val we = listOf(25, 31, 36, 39, 43, 48, 51, 53, 56, 58, 56, 50, 43, 42, 42, 42, 37, 32, 30, 28, 25, 26, 27, 26)
    val profile = HourlySleepProfile(
        points = (0..23).map { h ->
            HourlySleepPoint(
                hour = h,
                weekdayPercent = wd[h].toDouble(),
                weekendPercent = we[h].toDouble(),
                overallPercent = (wd[h] * 5.0 + we[h] * 2.0) / 7.0,
            )
        },
        weekdayDays = 1196,
        weekendDays = 479,
    )

    DarkHourTheme {
        Surface {
            HourlySleepProfileSection(
                profile = profile,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}

@LightDarkPreviews
@Composable
private fun PhaseDriftChartPreview() {
    val medians = listOf(85.5, 47.0, 9.1, 5.0, 89.5, 99.5, 100.8, 102.5)
    val breakdown = PhaseDriftBreakdown(
        buckets = medians.mapIndexed { i, med ->
            PhaseDriftBucket(
                startHour = i * 3,
                endHour = i * 3 + 3,
                transitionCount = 120,
                medianDriftMinutes = med,
                meanDriftMinutes = med,
            )
        },
        overallMedianDriftMinutes = 52.0,
        totalTransitions = 960,
    )

    DarkHourTheme {
        Surface {
            PhaseDriftChartSection(
                breakdown = breakdown,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}

@LightDarkPreviews
@Composable
private fun SleepStagesCardPreview() {
    DarkHourTheme {
        Surface {
            SleepStagesCard(
                summary = SleepStagesSummary(
                    deepPercent = 17,
                    remPercent = 19,
                    lightPercent = 64,
                    deepMinutesPerDay = 76.0,
                    remMinutesPerDay = 82.0,
                    lightMinutesPerDay = 278.0,
                    stagedDayCount = 1600,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            )
        }
    }
}
