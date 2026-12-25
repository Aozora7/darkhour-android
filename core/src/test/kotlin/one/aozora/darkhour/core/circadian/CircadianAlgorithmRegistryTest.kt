package one.aozora.darkhour.core.circadian

import one.aozora.darkhour.core.circadian.csf.SyntheticOptions
import one.aozora.darkhour.core.circadian.csf.generateSyntheticRecords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class CircadianAlgorithmRegistryTest {

    @Test
    fun loadsParametersFromTheResourceInDeclaredOrder() {
        assertEquals(
            listOf("tau_prior", "phase_noise", "tau_noise", "measurement_kappa", "smoothing_days", "duration_smoothing_sigma"),
            CircadianAlgorithmRegistry.algorithm(CircadianAlgorithmRegistry.CSF_ID).parameters.map { it.key },
        )
        assertEquals(
            listOf(
                "obs_sigma",
                "phase_sigma",
                "drift_diffusion",
                "regime_jump",
                "outlier_prob",
                "forecast_history_blend",
                "duration_smoothing_sigma",
            ),
            CircadianAlgorithmRegistry.algorithm(CircadianAlgorithmRegistry.CIRCULAR_SSM_ID).parameters.map { it.key },
        )

        CircadianAlgorithmRegistry.algorithms.forEach { definition ->
            assertEquals(definition.parameters.size, definition.parameters.map { it.key }.toSet().size)
            assertEquals(
                DEFAULT_DURATION_SMOOTHING_SIGMA_DAYS,
                definition.parameters.single { it.key == "duration_smoothing_sigma" }.defaultValue,
                0.0,
            )
        }
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsDuplicateParameterKeysInAResource() {
        CircadianAlgorithmParameters.parse(
            StringReader(
                "test-v1\ttau\tTau\t24.0\t22.0\t28.0\t60\t1\th\n" +
                    "test-v1\ttau\tTau again\t25.0\t22.0\t28.0\t60\t1\th",
            ),
        )
    }

    @Test
    fun clampsOverridesToTheParameterRange() {
        val values = CircadianAlgorithmRegistry.resolvedValues(
            CircadianAlgorithmRegistry.CIRCULAR_SSM_ID,
            mapOf("obs_sigma" to 99.0),
        )

        assertEquals(4.0, values.getValue("obs_sigma"), 0.0)
    }

    @Test
    fun fallsBackToDefaultAlgorithmForUnknownId() {
        assertEquals(
            CircadianAlgorithmRegistry.defaultAlgorithm.id,
            CircadianAlgorithmRegistry.algorithm("unknown-legacy-id").id,
        )
    }

    @Test
    fun executesEveryRegisteredAlgorithm() {
        val records = generateSyntheticRecords(SyntheticOptions(days = 45, tau = 24.5, noise = 0.0))

        CircadianAlgorithmRegistry.algorithms.forEach { definition ->
            val analysis = CircadianAlgorithmRegistry.analyze(records, algorithmId = definition.id)
            assertEquals(definition.id, analysis.algorithmId)
            assertTrue(analysis.days.isNotEmpty())
            assertTrue(analysis.days.all { it.localTau.isFinite() && it.nightStartHour.isFinite() })
        }
    }
}
