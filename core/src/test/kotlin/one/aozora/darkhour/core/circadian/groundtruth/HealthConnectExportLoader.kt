package one.aozora.darkhour.core.circadian.groundtruth

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.core.model.SleepStageInterval
import one.aozora.darkhour.core.model.SleepStageLevel
import one.aozora.darkhour.core.model.SleepStages
import one.aozora.darkhour.core.model.calculateSleepScore
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

internal const val HEALTH_CONNECT_SLEEP_EXPORT_FORMAT = "one.aozora.darkhour.health-connect.sleep"
internal const val HEALTH_CONNECT_SLEEP_EXPORT_SCHEMA_VERSION = 1

data class LoadedHealthConnectExport(
    val zoneId: ZoneId,
    val rawSessionCount: Int,
    val analysisRecords: List<SleepRecord>,
)

/**
 * Pure JVM loader for Dark Hour's versioned Health Connect JSON exports.
 *
 * Mirrors the app's stage mapping, sleep-score calculation, and overlap
 * consolidation so `:core` evaluation runners and prediction exporters see
 * the same canonical analysis episodes as the Android app.
 */
object HealthConnectExportLoader {
    fun load(
        path: Path,
        zoneOverride: ZoneId? = null,
        ownedPackageName: String? = DEFAULT_OWNED_PACKAGE_NAME,
    ): LoadedHealthConnectExport {
        val root = Files.newBufferedReader(path, StandardCharsets.UTF_8).use { reader ->
            JsonParser.parseReader(reader).asJsonObject
        }
        val format = root.stringOrNull("format")
        require(format == HEALTH_CONNECT_SLEEP_EXPORT_FORMAT) {
            "Unsupported sleep export format in $path: $format"
        }
        val schemaVersion = root.intOrNull("schemaVersion")
        require(schemaVersion == HEALTH_CONNECT_SLEEP_EXPORT_SCHEMA_VERSION) {
            "Unsupported sleep export schemaVersion in $path: $schemaVersion"
        }
        val exportZone = root.stringOrNull("zoneId")?.let(ZoneId::of) ?: ZoneOffset.UTC
        val fallbackZone = zoneOverride ?: exportZone
        val sleepArray = root.getAsJsonArray("sleep")
            ?: throw IllegalArgumentException("Missing 'sleep' array in $path")

        val candidates = mutableListOf<ExportedSleepCandidate>()
        for (element in sleepArray) {
            if (!element.isJsonObject) continue
            parseCandidate(element.asJsonObject, fallbackZone)?.let { candidates += it }
        }
        val consolidated = resolveAnalysisRecords(candidates, ownedPackageName)
        return LoadedHealthConnectExport(
            zoneId = exportZone,
            rawSessionCount = candidates.size,
            analysisRecords = consolidated.map(ExportedSleepCandidate::record),
        )
    }

    private fun parseCandidate(
        obj: JsonObject,
        fallbackZone: ZoneId,
    ): ExportedSleepCandidate? {
        val startTime = obj.stringOrNull("startTime")?.let { runCatching { Instant.parse(it) }.getOrNull() }
            ?: return null
        val endTime = obj.stringOrNull("endTime")?.let { runCatching { Instant.parse(it) }.getOrNull() }
            ?: return null
        if (!startTime.isBefore(endTime)) return null

        val startOffset = obj.stringOrNull("startZoneOffset")
            ?.let { runCatching { ZoneOffset.of(it) }.getOrNull() }
            ?: fallbackZone.rules.getOffset(startTime)
        val endOffset = obj.stringOrNull("endZoneOffset")
            ?.let { runCatching { ZoneOffset.of(it) }.getOrNull() }
            ?: fallbackZone.rules.getOffset(endTime)

        val rawStages = parseRawStages(obj.get("stages"), startTime, endTime)
        val mappedStages = rawStages.map(ParsedStage::interval)
        val specificStageSeconds = rawStages.sumOf { stage ->
            if (stage.isSpecific) stage.interval.seconds.toLong().coerceAtLeast(0L) else 0L
        }

        val duration = Duration.between(startTime, endTime)
        val stageMinutes = mappedStages
            .groupingBy(SleepStageInterval::level)
            .fold(0) { total, stage -> total + stage.seconds }
            .mapValues { (_, seconds) -> seconds / 60 }
        val wakeMinutes = stageMinutes[SleepStageLevel.WAKE] ?: 0
        val totalMinutes = duration.toMinutes().toInt().coerceAtLeast(0)
        val asleepMinutes = if (mappedStages.isEmpty()) {
            totalMinutes
        } else {
            (totalMinutes - wakeMinutes).coerceAtLeast(0)
        }

        val metadata = obj.objectOrNull("metadata")
        val sourceRecordId = metadata?.stringOrNull("id")?.ifBlank { null }
        val sourcePackageName = metadata?.objectOrNull("dataOrigin")?.stringOrNull("packageName")?.ifBlank { null }
        val recordingMethod = metadata?.intOrNull("recordingMethod") ?: RECORDING_METHOD_UNKNOWN
        val lastModified = metadata?.stringOrNull("lastModifiedTime")
            ?.let { runCatching { Instant.parse(it) }.getOrNull() }
            ?: Instant.EPOCH

        val raw = SleepRecord(
            logId = stableLogId(sourceRecordId.orEmpty(), startTime.toEpochMilli(), endTime.toEpochMilli()),
            dateOfSleep = startTime.atOffset(startOffset).toLocalDate(),
            startTime = startTime,
            endTime = endTime,
            durationMs = duration.toMillis(),
            durationHours = duration.toMillis() / MILLIS_PER_HOUR,
            efficiency = if (totalMinutes > 0) asleepMinutes * 100 / totalMinutes else 0,
            minutesAsleep = asleepMinutes,
            minutesAwake = wakeMinutes,
            isMainSleep = duration >= MAIN_SLEEP_MINIMUM_DURATION,
            stages = if (mappedStages.isEmpty()) {
                null
            } else {
                SleepStages(
                    deep = stageMinutes[SleepStageLevel.DEEP] ?: 0,
                    light = stageMinutes[SleepStageLevel.LIGHT] ?: 0,
                    rem = stageMinutes[SleepStageLevel.REM] ?: 0,
                    wake = wakeMinutes,
                )
            },
            stageData = mappedStages,
            startZoneOffset = startOffset,
            endZoneOffset = endOffset,
        )

        return ExportedSleepCandidate(
            record = raw.copy(sleepScore = calculateSleepScore(raw)),
            sourceRecordId = sourceRecordId,
            sourcePackageName = sourcePackageName,
            sourceRecordingMethod = recordingMethod,
            sourceLastModifiedTime = lastModified,
            specificStageSeconds = specificStageSeconds,
            usableStageSeconds = mappedStages.sumOf { it.seconds.toLong().coerceAtLeast(0L) },
        )
    }

    private fun parseRawStages(
        element: JsonElement?,
        sessionStart: Instant,
        sessionEnd: Instant,
    ): List<ParsedStage> {
        if (element == null || !element.isJsonArray) return emptyList()
        return buildList {
            for (item in element.asJsonArray) {
                if (!item.isJsonObject) continue
                val obj = item.asJsonObject
                val st: Instant = obj.stringOrNull("startTime")?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: continue
                val en: Instant = obj.stringOrNull("endTime")?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: continue
                val stageCode = obj.intOrNull("stage") ?: continue
                val level = mapStageLevel(stageCode) ?: continue
                val clippedStart = maxOf(st, sessionStart)
                val clippedEnd = minOf(en, sessionEnd)
                val seconds = Duration.between(clippedStart, clippedEnd).seconds.toInt()
                if (seconds <= 0) continue
                add(
                    ParsedStage(
                        interval = SleepStageInterval(clippedStart, level, seconds),
                        isSpecific = stageCode != STAGE_TYPE_UNKNOWN && stageCode != STAGE_TYPE_SLEEPING,
                    ),
                )
            }
        }.sortedBy { it.interval.startTime }
    }

    private fun mapStageLevel(stageCode: Int): SleepStageLevel? = when (stageCode) {
        STAGE_TYPE_AWAKE, STAGE_TYPE_OUT_OF_BED, STAGE_TYPE_AWAKE_IN_BED -> SleepStageLevel.WAKE
        STAGE_TYPE_DEEP -> SleepStageLevel.DEEP
        STAGE_TYPE_REM -> SleepStageLevel.REM
        STAGE_TYPE_LIGHT, STAGE_TYPE_SLEEPING, STAGE_TYPE_UNKNOWN -> SleepStageLevel.LIGHT
        else -> null
    }
}

private data class ParsedStage(
    val interval: SleepStageInterval,
    val isSpecific: Boolean,
)

private data class ExportedSleepCandidate(
    val record: SleepRecord,
    val sourceRecordId: String?,
    val sourcePackageName: String?,
    val sourceRecordingMethod: Int,
    val sourceLastModifiedTime: Instant,
    val specificStageSeconds: Long,
    val usableStageSeconds: Long,
) {
    fun deduplicationIdentity(): String =
        sourceRecordId?.let { "health-connect:$it" } ?: "fallback:${record.logId}"

    fun stableIdentity(): String =
        "${sourcePackageName.orEmpty()}:${deduplicationIdentity()}"
}

private fun resolveAnalysisRecords(
    importedRecords: List<ExportedSleepCandidate>,
    ownedPackageName: String?,
): List<ExportedSleepCandidate> {
    if (importedRecords.isEmpty()) return emptyList()

    val records = importedRecords
        .groupBy(ExportedSleepCandidate::deduplicationIdentity)
        .values
        .map { group -> group.sortedWith(canonicalOrder(ownedPackageName)).first() }
        .sortedWith(candidateTimeOrder)
    if (records.size == 1) return records

    val analysisSets = DisjointSets(records.size)
    val sortedIndices = records.indices.sortedWith(
        compareBy<Int> { records[it].record.startTime }
            .thenBy { records[it].record.endTime }
            .thenBy { records[it].stableIdentity() },
    )
    val active = mutableListOf<Int>()
    for (currentIndex in sortedIndices) {
        val current = records[currentIndex]
        active.removeAll { activeIndex ->
            records[activeIndex].record.endTime <= current.record.startTime
        }
        for (activeIndex in active) {
            val other = records[activeIndex]
            val overlap = overlapMillis(current.record, other.record)
            if (overlap > 0L) {
                analysisSets.union(currentIndex, activeIndex)
            }
        }
        active += currentIndex
    }

    return records.indices
        .groupBy(analysisSets::find)
        .values
        .map { indices ->
            val members = indices.map(records::get)
            if (members.size == 1) members.single() else consolidateMembers(members, ownedPackageName)
        }
        .sortedWith(candidateTimeOrder)
}

private fun consolidateMembers(
    members: List<ExportedSleepCandidate>,
    ownedPackageName: String?,
): ExportedSleepCandidate {
    val ranked = members.sortedWith(canonicalOrder(ownedPackageName))
    val canonical = ranked.first()
    val unionStart = members.minOf { it.record.startTime }
    val unionEnd = members.maxOf { it.record.endTime }
    val startOwner = ranked.first { it.record.startTime == unionStart }
    val endOwner = ranked.first { it.record.endTime == unionEnd }
    val duration = Duration.between(unionStart, unionEnd)
    val startOffset = startOwner.record.startZoneOffset ?: canonical.record.startZoneOffset ?: ZoneOffset.UTC
    val endOffset = endOwner.record.endZoneOffset ?: canonical.record.endZoneOffset ?: startOffset
    val resolvedStages = resolveStages(ranked, unionStart, unionEnd)
    val stageSeconds = resolvedStages
        .groupingBy(SleepStageInterval::level)
        .fold(0L) { total, stage -> total + stage.seconds }
    val wakeMinutes = ((stageSeconds[SleepStageLevel.WAKE] ?: 0L) / 60L).toInt()
    val totalMinutes = duration.toMinutes().toInt().coerceAtLeast(0)
    val asleepMinutes = if (resolvedStages.isEmpty()) {
        totalMinutes
    } else {
        (totalMinutes - wakeMinutes).coerceAtLeast(0)
    }
    val durationMs = duration.toMillis()
    val raw = SleepRecord(
        logId = stableLogId(
            sourceId = members.map(ExportedSleepCandidate::stableIdentity).sorted().joinToString(prefix = "overlap:", separator = "|"),
            startMillis = unionStart.toEpochMilli(),
            endMillis = unionEnd.toEpochMilli(),
        ),
        dateOfSleep = unionStart.atOffset(startOffset).toLocalDate(),
        startTime = unionStart,
        endTime = unionEnd,
        durationMs = durationMs,
        durationHours = durationMs / MILLIS_PER_HOUR,
        efficiency = if (totalMinutes > 0) asleepMinutes * 100 / totalMinutes else 0,
        minutesAsleep = asleepMinutes,
        minutesAwake = wakeMinutes,
        isMainSleep = duration >= MAIN_SLEEP_MINIMUM_DURATION,
        stages = if (resolvedStages.isEmpty()) {
            null
        } else {
            SleepStages(
                deep = ((stageSeconds[SleepStageLevel.DEEP] ?: 0L) / 60L).toInt(),
                light = ((stageSeconds[SleepStageLevel.LIGHT] ?: 0L) / 60L).toInt(),
                rem = ((stageSeconds[SleepStageLevel.REM] ?: 0L) / 60L).toInt(),
                wake = wakeMinutes,
            )
        },
        stageData = resolvedStages,
        startZoneOffset = startOffset,
        endZoneOffset = endOffset,
    )
    return ExportedSleepCandidate(
        record = raw.copy(sleepScore = calculateSleepScore(raw)),
        sourceRecordId = null,
        sourcePackageName = null,
        sourceRecordingMethod = canonical.sourceRecordingMethod,
        sourceLastModifiedTime = members.maxOf(ExportedSleepCandidate::sourceLastModifiedTime),
        specificStageSeconds = resolvedStages.sumOf { it.seconds.toLong() },
        usableStageSeconds = resolvedStages.sumOf { it.seconds.toLong() },
    )
}

private fun resolveStages(
    rankedMembers: List<ExportedSleepCandidate>,
    unionStart: Instant,
    unionEnd: Instant,
): List<SleepStageInterval> {
    data class RankedStage(
        val rank: Int,
        val interval: SleepStageInterval,
        val endTime: Instant,
    )

    val stages = rankedMembers.flatMapIndexed { rank, member ->
        member.record.stageData.mapNotNull { stage ->
            val stageEnd = stage.startTime.plusSeconds(stage.seconds.toLong())
            val clippedStart = maxOf(stage.startTime, unionStart)
            val clippedEnd = minOf(stageEnd, unionEnd)
            if (clippedStart >= clippedEnd) {
                null
            } else {
                RankedStage(rank, stage.copy(startTime = clippedStart), clippedEnd)
            }
        }
    }
    if (stages.isEmpty()) return emptyList()

    val boundaries = buildSet {
        add(unionStart)
        add(unionEnd)
        stages.forEach {
            add(it.interval.startTime)
            add(it.endTime)
        }
    }.sorted()
    val resolved = mutableListOf<SleepStageInterval>()
    boundaries.zipWithNext().forEach { (segmentStart, segmentEnd) ->
        val winner = stages
            .asSequence()
            .filter { it.interval.startTime <= segmentStart && it.endTime >= segmentEnd }
            .minWithOrNull(compareBy<RankedStage> { it.rank }.thenBy { it.interval.level.ordinal })
            ?: return@forEach
        val seconds = Duration.between(segmentStart, segmentEnd).seconds.toInt()
        if (seconds <= 0) return@forEach
        val previous = resolved.lastOrNull()
        val previousEnd = previous?.startTime?.plusSeconds(previous.seconds.toLong())
        if (previous != null && previous.level == winner.interval.level && previousEnd == segmentStart) {
            resolved[resolved.lastIndex] = previous.copy(seconds = previous.seconds + seconds)
        } else {
            resolved += SleepStageInterval(segmentStart, winner.interval.level, seconds)
        }
    }
    return resolved
}

private fun canonicalOrder(ownedPackageName: String?) =
    compareByDescending<ExportedSleepCandidate> { it.specificStageSeconds }
        .thenByDescending { it.usableStageSeconds }
        .thenByDescending { it.record.durationMs }
        .thenByDescending { recordingMethodRank(it.sourceRecordingMethod) }
        .thenBy { isOwnedAppVariant(it.sourcePackageName, ownedPackageName) }
        .thenByDescending { it.sourceLastModifiedTime }
        .thenBy { it.sourcePackageName.orEmpty() }
        .thenBy { it.sourceRecordId.orEmpty() }
        .thenBy { it.record.logId }

private val candidateTimeOrder =
    compareBy<ExportedSleepCandidate> { it.record.startTime }
        .thenBy { it.record.endTime }
        .thenBy { it.stableIdentity() }

private fun recordingMethodRank(method: Int): Int = when (method) {
    RECORDING_METHOD_AUTOMATICALLY_RECORDED -> 3
    RECORDING_METHOD_ACTIVELY_RECORDED -> 2
    RECORDING_METHOD_UNKNOWN -> 1
    RECORDING_METHOD_MANUAL_ENTRY -> 0
    else -> 1
}

private fun isOwnedAppVariant(packageName: String?, ownedPackageName: String?): Boolean {
    if (ownedPackageName == null || packageName == null) return false
    val base = ownedPackageName.removeSuffix(".debug").removeSuffix(".demo")
    return packageName == base || packageName == "$base.debug" || packageName == "$base.demo"
}

private fun overlapMillis(first: SleepRecord, second: SleepRecord): Long =
    Duration.between(maxOf(first.startTime, second.startTime), minOf(first.endTime, second.endTime))
        .toMillis()
        .coerceAtLeast(0L)

private fun stableLogId(sourceId: String, startMillis: Long, endMillis: Long): Long {
    val identity = sourceId.ifBlank { "$startMillis:$endMillis" }
    val digest = MessageDigest.getInstance("SHA-256").digest(identity.toByteArray(StandardCharsets.UTF_8))
    return ByteBuffer.wrap(digest).long and Long.MAX_VALUE
}

private class DisjointSets(size: Int) {
    private val parents = IntArray(size) { it }
    private val ranks = IntArray(size)

    fun find(index: Int): Int {
        if (parents[index] != index) {
            parents[index] = find(parents[index])
        }
        return parents[index]
    }

    fun union(first: Int, second: Int) {
        val firstRoot = find(first)
        val secondRoot = find(second)
        if (firstRoot == secondRoot) return
        when {
            ranks[firstRoot] < ranks[secondRoot] -> parents[firstRoot] = secondRoot
            ranks[firstRoot] > ranks[secondRoot] -> parents[secondRoot] = firstRoot
            else -> {
                parents[secondRoot] = firstRoot
                ranks[firstRoot] += 1
            }
        }
    }
}

private fun JsonObject.stringOrNull(name: String): String? {
    val el = get(name) ?: return null
    return if (el.isJsonNull) null else el.asString
}

private fun JsonObject.intOrNull(name: String): Int? {
    val el = get(name) ?: return null
    return if (el.isJsonNull) null else el.asInt
}

private fun JsonObject.objectOrNull(name: String): JsonObject? {
    val el = get(name) ?: return null
    return if (el.isJsonObject) el.asJsonObject else null
}

private const val DEFAULT_OWNED_PACKAGE_NAME = "one.aozora.darkhour"
private const val MILLIS_PER_HOUR = 3_600_000.0
private val MAIN_SLEEP_MINIMUM_DURATION = Duration.ofHours(4)

private const val STAGE_TYPE_UNKNOWN = 0
private const val STAGE_TYPE_AWAKE = 1
private const val STAGE_TYPE_SLEEPING = 2
private const val STAGE_TYPE_OUT_OF_BED = 3
private const val STAGE_TYPE_LIGHT = 4
private const val STAGE_TYPE_DEEP = 5
private const val STAGE_TYPE_REM = 6
private const val STAGE_TYPE_AWAKE_IN_BED = 7

private const val RECORDING_METHOD_UNKNOWN = 0
private const val RECORDING_METHOD_ACTIVELY_RECORDED = 1
private const val RECORDING_METHOD_AUTOMATICALLY_RECORDED = 2
private const val RECORDING_METHOD_MANUAL_ENTRY = 3
