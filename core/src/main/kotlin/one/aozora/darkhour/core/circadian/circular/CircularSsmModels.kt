package one.aozora.darkhour.core.circadian.circular

import one.aozora.darkhour.core.circadian.CircadianAnalysis
import one.aozora.darkhour.core.circadian.CircadianDay
import one.aozora.darkhour.core.model.SleepRecord

const val CIRCULAR_SSM_ALGORITHM_ID = "circular-ssm-v1"

/**
 * Configuration for the 2D circular-phase / switching-drift state-space
 * estimator (`circular-ssm-v1`).
 */
data class CircularSsmConfig(
    val obsSigmaHours: Double = 2.25,
    val phaseSigmaHours: Double = 0.55,
    val driftDiffusionProb: Double = 0.004,
    val regimeJumpProb: Double = 0.0040,
    val outlierProb: Double = 0.10,
    val forecastHistoryBlend: Double = 0.72,
    val forecastFastCap: Double = 1.15,
    val forecastRevertTauDays: Double = 10.0,
    val phaseBins: Int = DEFAULT_PHASE_BINS,
    val driftMin: Double = DEFAULT_DRIFT_MIN,
    val driftMax: Double = DEFAULT_DRIFT_MAX,
    val driftStep: Double = DEFAULT_DRIFT_STEP,
) {
    init {
        require(obsSigmaHours > 0.0 && obsSigmaHours.isFinite())
        require(phaseSigmaHours > 0.0 && phaseSigmaHours.isFinite())
        require(driftDiffusionProb in 0.0..0.49)
        require(regimeJumpProb in 0.0..0.5)
        require(outlierProb in 0.0..0.99)
        require(forecastHistoryBlend in 0.0..1.0)
        require(forecastFastCap > 0.0 && forecastFastCap.isFinite())
        require(forecastRevertTauDays > 0.0 && forecastRevertTauDays.isFinite())
        require(phaseBins >= 12)
        require(driftMin < driftMax && driftStep > 0.0)
    }

    companion object {
        const val DEFAULT_PHASE_BINS = 48
        const val DEFAULT_DRIFT_MIN = -1.6
        const val DEFAULT_DRIFT_MAX = 2.6
        const val DEFAULT_DRIFT_STEP = 0.2
    }
}

internal data class CircularSsmAnchor(
    val dayNumber: Int,
    val clockHour: Double,
    val weight: Double,
    val record: SleepRecord,
)

internal data class CircularSsmDayState(
    val dayNumber: Int,
    val phase: Double,
    val drift: Double,
    val concentration: Double,
    val isForecast: Boolean,
)

data class CircularSsmAnalysis(
    override val globalTau: Double,
    override val globalDailyDrift: Double,
    override val days: List<CircadianDay>,
    override val algorithmId: String = CIRCULAR_SSM_ALGORITHM_ID,
    override val tau: Double = globalTau,
    override val dailyDrift: Double = globalDailyDrift,
    override val rSquared: Double = 0.0,
    val anchorCount: Int,
) : CircadianAnalysis
