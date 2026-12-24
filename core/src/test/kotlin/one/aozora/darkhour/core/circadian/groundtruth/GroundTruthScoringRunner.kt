package one.aozora.darkhour.core.circadian.groundtruth

import one.aozora.darkhour.core.circadian.CircadianAlgorithmRegistry
import java.nio.file.Path

/** Explicit real-data evaluation entry point; never executed by the unit-test task. */
object GroundTruthScoringRunner {
    @JvmStatic
    fun main(args: Array<String>) {
        val options = args.associate { argument ->
            val (key, value) = argument.removePrefix("--").split('=', limit = 2)
            key to value
        }
        val dataDir = options["data-dir"]?.let(Path::of) ?: GroundTruthFixtures.defaultDataDir
        check(GroundTruthFixtures.isAvailable(dataDir)) {
            "No *$GROUND_TRUTH_COMPANION_SUFFIX companion files found in $dataDir."
        }
        val requested = options["algorithms"] ?: "all"
        val algorithms = if (requested == "all") {
            CircadianAlgorithmRegistry.algorithms
        } else {
            requested.split(',').map(CircadianAlgorithmRegistry::algorithm)
        }
        val datasets = GroundTruthFixtures.loadAll(dataDir)
        check(datasets.all { it.records.isNotEmpty() && it.overlay.isNotEmpty() && it.controlPoints.isNotEmpty() }) {
            "Every ground-truth dataset must contain sleep records, an overlay, and control points."
        }

        for (algorithm in algorithms) {
            for (dataset in datasets) {
                val prediction = CircadianAlgorithmRegistry.analyze(
                    records = dataset.records,
                    algorithmId = algorithm.id,
                ).toGroundTruthPrediction()
                val score = scoreAgainstGroundTruth(prediction, dataset)
                check(score.pairedDays > 0 && score.meanAbsolutePhaseErrorHours.isFinite()) {
                    "${algorithm.id}/${dataset.id} produced an invalid score."
                }
                println(score.summary(dataset.id, algorithm.id))
            }
        }
    }
}
