package one.aozora.darkhour.core.circadian.groundtruth

import one.aozora.darkhour.core.circadian.CircadianAlgorithmRegistry
import one.aozora.darkhour.core.model.SleepRecord

/** Adapter for the circular state-space estimator. */
object CircularSsmGroundTruthAlgorithm : GroundTruthAlgorithm {
    override val id = CircadianAlgorithmRegistry.CIRCULAR_SSM_ID

    override fun analyze(records: List<SleepRecord>): List<GroundTruthPredictionDay> =
        CircadianAlgorithmRegistry.analyze(records, algorithmId = id).toGroundTruthPrediction()
}
