package one.aozora.darkhour.core.circadian.groundtruth

import com.google.gson.stream.JsonWriter
import one.aozora.darkhour.core.circadian.CircadianAlgorithmRegistry
import one.aozora.darkhour.core.circadian.CircadianAnalysis
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

const val CIRCADIAN_PREDICTIONS_FORMAT = "one.aozora.darkhour.circadian-predictions"
const val CIRCADIAN_PREDICTIONS_SCHEMA_VERSION = 1

/**
 * Runs registered `:core` circadian estimators on a Dark Hour Health Connect
 * sleep JSON export and writes a JSON sidecar for the HTML review viewer.
 *
 * Intentionally separated from labeling tools so visual/manual ground-truth
 * labeling stays completely independent of current estimator outputs.
 */
object CircadianPredictionExporter {
    @JvmStatic
    fun main(args: Array<String>) {
        val options = args.associate { argument ->
            val (key, value) = argument.removePrefix("--").split('=', limit = 2)
            key to value
        }
        val inputArg = options["input"].orEmpty().trim()
        require(inputArg.isNotEmpty()) {
            "Pass -PexportInput=<path-to-health-connect-sleep.json> to :core:exportCircadianPredictions."
        }
        val inputPath = Path.of(inputArg).toAbsolutePath().normalize()
        require(Files.isRegularFile(inputPath)) {
            "Sleep export not found: $inputPath"
        }
        val requested = options["algorithms"] ?: "all"
        val algorithms = if (requested == "all") {
            CircadianAlgorithmRegistry.algorithms
        } else {
            requested.split(',').filter(String::isNotBlank).map { id ->
                CircadianAlgorithmRegistry.algorithm(id).also {
                    require(it.id == id) { "Unknown algorithm: $id" }
                }
            }
        }
        val extraDays = (options["extra-days"] ?: "0").toInt().coerceAtLeast(0)
        val outputArg = Path.of(options.getValue("output"))
        val outputFile = if (outputArg.fileName.toString().endsWith(".json")) {
            outputArg
        } else {
            val stem = inputPath.fileName.toString().removeSuffix(".json")
            outputArg.resolve("$stem.predictions.json")
        }

        val export = HealthConnectExportLoader.load(inputPath)
        val analyses = algorithms.map { definition ->
            CircadianAlgorithmRegistry.analyze(
                records = export.analysisRecords,
                extraDays = extraDays,
                algorithmId = definition.id,
            )
        }
        writePredictions(
            outputFile = outputFile,
            sourceFile = inputPath.fileName.toString(),
            zoneId = export.zoneId.id,
            rawSessionCount = export.rawSessionCount,
            analysisRecordCount = export.analysisRecords.size,
            analyses = analyses,
        )
        println("Wrote ${analyses.size} algorithm prediction(s) to ${outputFile.toAbsolutePath()}")
    }

    internal fun writePredictions(
        outputFile: Path,
        sourceFile: String,
        zoneId: String,
        rawSessionCount: Int,
        analysisRecordCount: Int,
        analyses: List<CircadianAnalysis>,
    ) {
        outputFile.parent?.let { Files.createDirectories(it) }
        Files.newBufferedWriter(outputFile, StandardCharsets.UTF_8).use { buffered ->
            JsonWriter(buffered).use { writer ->
                writer.setIndent("  ")
                writer.beginObject()
                writer.name("format").value(CIRCADIAN_PREDICTIONS_FORMAT)
                writer.name("schemaVersion").value(CIRCADIAN_PREDICTIONS_SCHEMA_VERSION.toLong())
                writer.name("generatedAt").value(Instant.now().toString())
                writer.name("sourceFile").value(sourceFile)
                writer.name("zoneId").value(zoneId)
                writer.name("rawSessionCount").value(rawSessionCount.toLong())
                writer.name("analysisRecordCount").value(analysisRecordCount.toLong())
                writer.name("algorithms").beginArray()
                for (analysis in analyses) {
                    writer.beginObject()
                    writer.name("id").value(analysis.algorithmId)
                    writer.name("globalTau").value(analysis.globalTau)
                    writer.name("globalDailyDrift").value(analysis.globalDailyDrift)
                    writer.name("rSquared").value(analysis.rSquared)
                    writer.name("days").beginArray()
                    for (day in analysis.days) {
                        writer.beginObject()
                        writer.name("date").value(day.date.toString())
                        writer.name("nightStartHour").value(day.nightStartHour)
                        writer.name("nightEndHour").value(day.nightEndHour)
                        writer.name("confidenceScore").value(day.confidenceScore)
                        writer.name("overlayConfidence").value(day.overlayConfidence)
                        writer.name("confidence").value(day.confidence.name)
                        writer.name("localTau").value(day.localTau)
                        writer.name("localDrift").value(day.localDrift)
                        writer.name("isForecast").value(day.isForecast)
                        writer.name("isGap").value(day.isGap)
                        writer.endObject()
                    }
                    writer.endArray()
                    writer.endObject()
                }
                writer.endArray()
                writer.endObject()
            }
        }
    }
}
