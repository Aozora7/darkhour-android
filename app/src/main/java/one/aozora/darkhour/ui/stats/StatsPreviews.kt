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
