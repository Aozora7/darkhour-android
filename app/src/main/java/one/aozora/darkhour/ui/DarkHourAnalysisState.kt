package one.aozora.darkhour.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import one.aozora.darkhour.core.circadian.CircadianAnalysis
import one.aozora.darkhour.core.circadian.CircadianAnalyzer
import one.aozora.darkhour.core.circadian.CircadianDay
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.core.periodogram.PeriodogramResult
import one.aozora.darkhour.core.periodogram.buildPeriodogramAnchors
import one.aozora.darkhour.core.periodogram.computePeriodogram
import one.aozora.darkhour.ui.settings.AppSettings

internal data class DerivedSleepAnalysis(
    val state: SleepAnalysisState,
    val displayRecords: List<SleepRecord>,
    val actogramAnalysis: CircadianAnalysis,
    val hideActogramForecastTail: Boolean,
)

@Composable
internal fun rememberDerivedSleepAnalysis(
    displayRecords: List<SleepRecord>,
    analysisRecords: List<SleepRecord>,
    settings: AppSettings,
    developerState: DeveloperCircadianState,
): DerivedSleepAnalysis {
    val filteredDisplayRecords = remember(displayRecords, settings.includeNaps) {
        displayRecords.filteredByNapPreference(settings.includeNaps)
    }
    val filteredAnalysisRecords = remember(analysisRecords, settings.includeNaps) {
        analysisRecords.filteredByNapPreference(settings.includeNaps)
    }
    val activeOverrides = developerState.activeOverrides
    val requestedForecastDays = settings.forecastDays.coerceAtLeast(0)
    val actogramForecastDays = actogramForecastDays(requestedForecastDays)

    var actogramAnalysis by remember {
        mutableStateOf(emptyCircadianAnalysis(developerState.algorithmId))
    }
    var periodogram by remember { mutableStateOf(PeriodogramResult.Empty) }

    LaunchedEffect(
        filteredAnalysisRecords,
        actogramForecastDays,
        developerState.algorithmId,
        activeOverrides,
    ) {
        actogramAnalysis = if (filteredAnalysisRecords.isEmpty()) {
            emptyCircadianAnalysis(developerState.algorithmId)
        } else {
            withContext(Dispatchers.Default) {
                CircadianAnalyzer.analyze(
                    filteredAnalysisRecords,
                    extraDays = actogramForecastDays,
                    algorithmId = developerState.algorithmId,
                    overrides = activeOverrides,
                )
            }
        }
    }

    LaunchedEffect(filteredAnalysisRecords) {
        periodogram = if (filteredAnalysisRecords.isEmpty()) {
            PeriodogramResult.Empty
        } else {
            withContext(Dispatchers.Default) {
                computePeriodogram(buildPeriodogramAnchors(filteredAnalysisRecords))
            }
        }
    }

    val hideActogramForecastTail = remember(actogramAnalysis, requestedForecastDays) {
        actogramAnalysis.days.count { it.isForecast } > requestedForecastDays
    }
    val analysis = remember(actogramAnalysis, hideActogramForecastTail) {
        if (hideActogramForecastTail && actogramAnalysis.days.isNotEmpty()) {
            TrimmedForecastCircadianAnalysis(
                source = actogramAnalysis,
                days = actogramAnalysis.days.dropLast(1),
            )
        } else {
            actogramAnalysis
        }
    }

    return DerivedSleepAnalysis(
        state = SleepAnalysisState(
            records = filteredAnalysisRecords,
            analysis = analysis,
            periodogram = periodogram,
        ),
        displayRecords = filteredDisplayRecords,
        actogramAnalysis = actogramAnalysis,
        hideActogramForecastTail = hideActogramForecastTail,
    )
}

internal fun emptyCircadianAnalysis(algorithmId: String): CircadianAnalysis =
    EmptyCircadianAnalysis(algorithmId)

private data class EmptyCircadianAnalysis(
    override val algorithmId: String,
) : CircadianAnalysis {
    override val globalTau: Double = 24.0
    override val globalDailyDrift: Double = 0.0
    override val days: List<CircadianDay> = emptyList()
    override val tau: Double = 24.0
    override val dailyDrift: Double = 0.0
    override val rSquared: Double = 0.0
}

private data class TrimmedForecastCircadianAnalysis(
    private val source: CircadianAnalysis,
    override val days: List<CircadianDay>,
) : CircadianAnalysis by source

internal fun List<SleepRecord>.filteredByNapPreference(
    includeNaps: Boolean,
): List<SleepRecord> = if (includeNaps) this else filter(SleepRecord::isMainSleep)

internal fun actogramForecastDays(forecastDays: Int): Int =
    if (forecastDays > 0) forecastDays + 1 else 0
