package one.aozora.darkhour.core.circadian.groundtruth

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import one.aozora.darkhour.core.model.SleepRecord
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.stream.Collectors

const val GROUND_TRUTH_COMPANION_FORMAT = "one.aozora.darkhour.ground-truth"
const val GROUND_TRUTH_COMPANION_SCHEMA_VERSION = 1
const val GROUND_TRUTH_COMPANION_SUFFIX = ".ground-truth.json"
const val DEFAULT_NIGHT_DURATION_HOURS = 8.0

enum class GroundTruthConfidence {
    HIGH,
    MEDIUM,
    LOW,
    ;

    companion object {
        fun parse(value: String?): GroundTruthConfidence = when (value?.lowercase(Locale.ROOT)) {
            null, "high" -> HIGH
            "medium" -> MEDIUM
            "low" -> LOW
            else -> throw IllegalArgumentException("Unknown ground-truth confidence: $value")
        }
    }
}

enum class GroundTruthRegimeKind {
    FREE_RUNNING,
    ENTRAINED,
    ALARM_TRUNCATED,
    BIPHASIC,
    TRANSITION,
    AMBIGUOUS,
    GAP,
    ;

    companion object {
        fun parse(value: String): GroundTruthRegimeKind = when (value.lowercase(Locale.ROOT)) {
            "free_running" -> FREE_RUNNING
            "entrained" -> ENTRAINED
            "alarm_truncated" -> ALARM_TRUNCATED
            "biphasic" -> BIPHASIC
            "transition" -> TRANSITION
            "ambiguous" -> AMBIGUOUS
            "gap" -> GAP
            else -> throw IllegalArgumentException("Unknown ground-truth regime kind: $value")
        }
    }
}

data class GroundTruthRegime(
    val startDate: LocalDate,
    val endDate: LocalDate,
    val kind: GroundTruthRegimeKind,
    val scorable: Boolean = kind != GroundTruthRegimeKind.GAP,
    val note: String? = null,
) {
    init {
        require(!endDate.isBefore(startDate)) {
            "Regime endDate ($endDate) must not precede startDate ($startDate)"
        }
    }

    fun contains(date: LocalDate): Boolean = !date.isBefore(startDate) && !date.isAfter(endDate)
}

data class GroundTruthMetadata(
    val skillVersion: String? = null,
    val model: String? = null,
    val createdAt: String? = null,
)

/**
 * Sleep export + companion ground-truth annotation loaded from `/data`.
 */
data class GroundTruthDataset(
    val id: String,
    /** Time zone (or fixed offset) in which control-point hours were authored. */
    val annotationZone: ZoneId,
    val records: List<SleepRecord>,
    val overlay: List<GroundTruthOverlayDay>,
    val controlPoints: List<GroundTruthControlPoint>,
    val regimes: List<GroundTruthRegime> = emptyList(),
    val metadata: GroundTruthMetadata? = null,
)

data class GroundTruthOverlayDay(
    val date: LocalDate,
    val nightStartHour: Double,
    val nightEndHour: Double,
    val confidence: GroundTruthConfidence = GroundTruthConfidence.HIGH,
    val scorable: Boolean = true,
)

data class GroundTruthControlPoint(
    val date: LocalDate,
    /** Unwrapped biological-night midpoint hour in [GroundTruthDataset.annotationZone]. */
    val midpointHour: Double,
    val nightDurationHours: Double? = null,
    val confidence: GroundTruthConfidence = GroundTruthConfidence.HIGH,
    val note: String? = null,
)

data class GroundTruthCompanion(
    val sourceFile: String,
    val annotationZone: ZoneId,
    val interpolation: String,
    val defaultNightDurationHours: Double,
    val controlPoints: List<GroundTruthControlPoint>,
    val regimes: List<GroundTruthRegime>,
    val metadata: GroundTruthMetadata? = null,
)

object GroundTruthFixtures {
    val defaultDataDir: Path = Path.of("data")

    /** Private ground-truth companion files are optional and never required in CI. */
    fun isAvailable(dataDir: Path = defaultDataDir): Boolean =
        discoverCompanionFiles(dataDir).isNotEmpty()

    fun discoverCompanionFiles(dataDir: Path = defaultDataDir): List<Path> {
        if (!Files.isDirectory(dataDir)) return emptyList()
        Files.list(dataDir).use { stream ->
            return stream
                .filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(GROUND_TRUTH_COMPANION_SUFFIX) }
                .sorted(compareBy { it.fileName.toString() })
                .collect(Collectors.toList())
        }
    }

    fun loadAll(dataDir: Path = defaultDataDir): List<GroundTruthDataset> =
        discoverCompanionFiles(dataDir).map(::loadCompanionFile)

    fun load(id: String, dataDir: Path = defaultDataDir): GroundTruthDataset =
        loadCompanionFile(
            discoverCompanionFiles(dataDir).singleOrNull { datasetId(it) == id }
                ?: throw IllegalArgumentException("No ground-truth companion found for '$id' in $dataDir"),
        )

    fun loadCompanionFile(companionPath: Path): GroundTruthDataset {
        val companion = parseCompanion(companionPath)
        val sourcePath = companionPath.parent.resolve(companion.sourceFile).normalize()
        require(Files.isRegularFile(sourcePath)) {
            "Missing paired sleep export '$sourcePath' referenced by $companionPath"
        }
        val export = HealthConnectExportLoader.load(
            path = sourcePath,
            zoneOverride = companion.annotationZone,
        )
        val overlay = expandOverlay(
            controlPoints = companion.controlPoints,
            defaultNightDurationHours = companion.defaultNightDurationHours,
            regimes = companion.regimes,
        )
        return GroundTruthDataset(
            id = datasetId(companionPath),
            annotationZone = companion.annotationZone,
            records = export.analysisRecords,
            overlay = overlay,
            controlPoints = companion.controlPoints,
            regimes = companion.regimes,
            metadata = companion.metadata,
        )
    }

    fun parseCompanion(companionPath: Path): GroundTruthCompanion {
        val root = Files.newBufferedReader(companionPath, StandardCharsets.UTF_8).use { reader ->
            JsonParser.parseReader(reader).asJsonObject
        }
        val format = root.reqString("format", companionPath)
        require(format == GROUND_TRUTH_COMPANION_FORMAT) {
            "Unsupported ground-truth format in $companionPath: $format"
        }
        val schemaVersion = root.get("schemaVersion")?.takeIf { !it.isJsonNull }?.asInt
        require(schemaVersion == GROUND_TRUTH_COMPANION_SCHEMA_VERSION) {
            "Unsupported ground-truth schemaVersion in $companionPath: $schemaVersion"
        }
        val sourceFile = root.reqString("sourceFile", companionPath)
        val annotationZone = ZoneId.of(root.reqString("annotationZone", companionPath))
        val interpolation = root.optString("interpolation") ?: "linear"
        require(interpolation == "linear") {
            "Unsupported interpolation '$interpolation' in $companionPath (expected 'linear')"
        }
        val defaultDuration = root.optDouble("defaultNightDurationHours") ?: DEFAULT_NIGHT_DURATION_HOURS
        require(defaultDuration in 2.0..16.0) {
            "defaultNightDurationHours must be in 2.0..16.0 in $companionPath, got $defaultDuration"
        }

        val cpArray = root.getAsJsonArray("controlPoints")
            ?: throw IllegalArgumentException("Missing 'controlPoints' array in $companionPath")
        val controlPoints = cpArray.map { element ->
            val obj = element.asJsonObject
            val date = LocalDate.parse(obj.reqString("date", companionPath))
            val midpoint = obj.reqDouble("midpointHour", companionPath)
            val duration = obj.optDouble("nightDurationHours")
            if (duration != null) {
                require(duration in 2.0..16.0) {
                    "nightDurationHours on $date must be in 2.0..16.0, got $duration"
                }
            }
            GroundTruthControlPoint(
                date = date,
                midpointHour = midpoint,
                nightDurationHours = duration,
                confidence = GroundTruthConfidence.parse(obj.optString("confidence")),
                note = obj.optString("note"),
            )
        }
        require(controlPoints.size >= 2) {
            "Companion file $companionPath must define at least 2 controlPoints"
        }
        controlPoints.zipWithNext().forEach { (prev, next) ->
            require(next.date.isAfter(prev.date)) {
                "controlPoints in $companionPath must have strictly ascending dates (${prev.date} -> ${next.date})"
            }
        }

        val regimes = root.getAsJsonArray("regimes")?.map { element ->
            val obj = element.asJsonObject
            val kind = GroundTruthRegimeKind.parse(obj.reqString("kind", companionPath))
            val scorable = obj.optBoolean("scorable") ?: (kind != GroundTruthRegimeKind.GAP)
            require(!(kind == GroundTruthRegimeKind.GAP && scorable)) {
                "GAP regime in $companionPath must have scorable=false"
            }
            GroundTruthRegime(
                startDate = LocalDate.parse(obj.reqString("startDate", companionPath)),
                endDate = LocalDate.parse(obj.reqString("endDate", companionPath)),
                kind = kind,
                scorable = scorable,
                note = obj.optString("note"),
            )
        }.orEmpty()

        val metadata = root.get("metadata")
            ?.takeIf { it.isJsonObject }
            ?.asJsonObject
            ?.let { metaObj ->
                val createdAt = metaObj.optString("createdAt")?.trim()?.takeIf(String::isNotEmpty)
                if (createdAt != null) {
                    val validDate = runCatching { LocalDate.parse(createdAt) }.isSuccess ||
                        runCatching { Instant.parse(createdAt) }.isSuccess ||
                        runCatching { OffsetDateTime.parse(createdAt) }.isSuccess
                    require(validDate) {
                        "Invalid metadata.createdAt '$createdAt' in $companionPath (expected ISO date or timestamp)"
                    }
                }
                GroundTruthMetadata(
                    skillVersion = metaObj.optString("skillVersion")?.trim()?.takeIf(String::isNotEmpty),
                    model = metaObj.optString("model")?.trim()?.takeIf(String::isNotEmpty),
                    createdAt = createdAt,
                )
            }

        return GroundTruthCompanion(
            sourceFile = sourceFile,
            annotationZone = annotationZone,
            interpolation = interpolation,
            defaultNightDurationHours = defaultDuration,
            controlPoints = controlPoints,
            regimes = regimes,
            metadata = metadata,
        )
    }

    /**
     * Deterministically expands piecewise-linear control points + regime metadata
     * into daily [GroundTruthOverlayDay] rows.
     */
    fun expandOverlay(
        controlPoints: List<GroundTruthControlPoint>,
        defaultNightDurationHours: Double = DEFAULT_NIGHT_DURATION_HOURS,
        regimes: List<GroundTruthRegime> = emptyList(),
    ): List<GroundTruthOverlayDay> {
        if (controlPoints.isEmpty()) return emptyList()
        val days = mutableListOf<GroundTruthOverlayDay>()
        for (i in 0 until controlPoints.lastIndex) {
            val start = controlPoints[i]
            val end = controlPoints[i + 1]
            val spanDays = ChronoUnit.DAYS.between(start.date, end.date).toInt()
            val startDur = start.nightDurationHours ?: defaultNightDurationHours
            val endDur = end.nightDurationHours ?: defaultNightDurationHours
            val endOffset = if (i == controlPoints.lastIndex - 1) spanDays else spanDays - 1
            for (offset in 0..endOffset) {
                val date = start.date.plusDays(offset.toLong())
                val activeRegimes = regimes.filter { it.contains(date) }
                if (activeRegimes.any { it.kind == GroundTruthRegimeKind.GAP }) {
                    continue
                }
                val fraction = offset.toDouble() / spanDays.toDouble()
                val midpoint = start.midpointHour + fraction * (end.midpointHour - start.midpointHour)
                val halfDuration = (startDur + fraction * (endDur - startDur)) / 2.0
                val confidence = when {
                    offset == 0 -> start.confidence
                    offset == spanDays -> end.confidence
                    else -> lowerConfidence(start.confidence, end.confidence)
                }
                val scorable = activeRegimes.all(GroundTruthRegime::scorable)
                days += GroundTruthOverlayDay(
                    date = date,
                    nightStartHour = midpoint - halfDuration,
                    nightEndHour = midpoint + halfDuration,
                    confidence = confidence,
                    scorable = scorable,
                )
            }
        }
        return days
    }

    private fun lowerConfidence(a: GroundTruthConfidence, b: GroundTruthConfidence): GroundTruthConfidence =
        if (a.ordinal >= b.ordinal) a else b

    private fun datasetId(companionPath: Path): String =
        companionPath.fileName.toString().removeSuffix(GROUND_TRUTH_COMPANION_SUFFIX)
}

private fun JsonObject.reqString(name: String, path: Path): String =
    optString(name) ?: throw IllegalArgumentException("Missing string '$name' in $path")

private fun JsonObject.optString(name: String): String? {
    val el = get(name) ?: return null
    return if (el.isJsonNull) null else el.asString
}

private fun JsonObject.reqDouble(name: String, path: Path): Double =
    optDouble(name) ?: throw IllegalArgumentException("Missing number '$name' in $path")

private fun JsonObject.optDouble(name: String): Double? {
    val el = get(name) ?: return null
    return if (el.isJsonNull) null else el.asDouble
}

private fun JsonObject.optBoolean(name: String): Boolean? {
    val el = get(name) ?: return null
    return if (el.isJsonNull) null else el.asBoolean
}
