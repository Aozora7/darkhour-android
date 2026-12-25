package one.aozora.darkhour.core.circadian

import one.aozora.darkhour.core.circadian.circular.CIRCULAR_SSM_ALGORITHM_ID
import one.aozora.darkhour.core.circadian.circular.CircularSsmConfig
import one.aozora.darkhour.core.circadian.circular.analyzeCircadianCircularSsm
import one.aozora.darkhour.core.circadian.csf.CsfConfig
import one.aozora.darkhour.core.circadian.csf.CsfSmoothingConfig
import one.aozora.darkhour.core.circadian.csf.analyzeCircadianCsf
import one.aozora.darkhour.core.model.SleepRecord

/** UI-neutral description of one tunable numeric algorithm parameter. */
data class CircadianNumericParameter(
    val key: String,
    val label: String,
    val defaultValue: Double,
    val minValue: Double,
    val maxValue: Double,
    val steps: Int,
    val decimalPlaces: Int,
    val unit: String = "",
) {
    init {
        require(minValue < maxValue)
        require(defaultValue in minValue..maxValue)
        require(steps >= 0)
        require(decimalPlaces >= 0)
    }
}

/** Everything the app needs to present and execute one circadian algorithm. */
interface CircadianAlgorithmDefinition {
    val id: String
    val displayName: String
    val parameters: List<CircadianNumericParameter>

    fun analyze(
        records: List<SleepRecord>,
        extraDays: Int,
        values: Map<String, Double>,
    ): CircadianAnalysis
}

/**
 * Central catalog for selectable circadian estimators. Parameter metadata and
 * typed-config construction live beside each algorithm so app screens and
 * evaluation tools stay algorithm-neutral.
 */
object CircadianAlgorithmRegistry {
    const val CSF_ID = "csf-v1"
    const val CIRCULAR_SSM_ID = CIRCULAR_SSM_ALGORITHM_ID

    private val csf = object : CircadianAlgorithmDefinition {
        override val id = CSF_ID
        override val displayName = "CSF"
        override val parameters = CircadianAlgorithmParameters.forAlgorithm(id)

        override fun analyze(records: List<SleepRecord>, extraDays: Int, values: Map<String, Double>): CircadianAnalysis =
            analyzeCircadianCsf(
                records = records,
                extraDays = extraDays,
                smoothing = CsfSmoothingConfig(values.valueOf("smoothing_days")),
                config = CsfConfig.Default.copy(
                    tauPrior = values.valueOf("tau_prior"),
                    processNoisePhase = values.valueOf("phase_noise"),
                    processNoiseTau = values.valueOf("tau_noise"),
                    measurementKappaBase = values.valueOf("measurement_kappa"),
                    durationSmoothing = DurationSmoothingConfig(values.valueOf("duration_smoothing_sigma")),
                ),
            )
    }

    private val circularSsm = object : CircadianAlgorithmDefinition {
        override val id = CIRCULAR_SSM_ID
        override val displayName = "Circular state-space"
        override val parameters = CircadianAlgorithmParameters.forAlgorithm(id)

        override fun analyze(records: List<SleepRecord>, extraDays: Int, values: Map<String, Double>): CircadianAnalysis =
            analyzeCircadianCircularSsm(
                records = records,
                extraDays = extraDays,
                config = CircularSsmConfig(
                    obsSigmaHours = values.valueOf("obs_sigma"),
                    phaseSigmaHours = values.valueOf("phase_sigma"),
                    driftDiffusionProb = values.valueOf("drift_diffusion"),
                    regimeJumpProb = values.valueOf("regime_jump"),
                    outlierProb = values.valueOf("outlier_prob"),
                    forecastHistoryBlend = values.valueOf("forecast_history_blend"),
                ),
                durationSmoothing = DurationSmoothingConfig(values.valueOf("duration_smoothing_sigma")),
                algorithmId = CIRCULAR_SSM_ID,
            )
    }

    val algorithms: List<CircadianAlgorithmDefinition> = listOf(csf, circularSsm)
    val defaultAlgorithm: CircadianAlgorithmDefinition = csf

    fun algorithm(id: String): CircadianAlgorithmDefinition =
        algorithms.firstOrNull { it.id == id } ?: defaultAlgorithm

    fun resolvedValues(algorithmId: String, overrides: Map<String, Double>): Map<String, Double> {
        val definition = algorithm(algorithmId)
        return definition.parameters.associate { parameter ->
            val value = overrides[parameter.key]
                ?.takeIf { it.isFinite() }
                ?.coerceIn(parameter.minValue, parameter.maxValue)
                ?: parameter.defaultValue
            parameter.key to value
        }
    }

    fun analyze(
        records: List<SleepRecord>,
        extraDays: Int = 0,
        algorithmId: String = defaultAlgorithm.id,
        overrides: Map<String, Double> = emptyMap(),
    ): CircadianAnalysis {
        val definition = algorithm(algorithmId)
        return definition.analyze(records, extraDays, resolvedValues(definition.id, overrides))
            .withNormalizedOverlayConfidence()
    }

    private fun Map<String, Double>.valueOf(key: String): Double = checkNotNull(this[key])
}
