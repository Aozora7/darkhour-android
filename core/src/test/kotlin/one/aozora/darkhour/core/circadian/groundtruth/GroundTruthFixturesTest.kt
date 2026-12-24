package one.aozora.darkhour.core.circadian.groundtruth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneId

class GroundTruthFixturesTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun loadsCompanionJsonAndExpandsOverlayWithRegimesAndGaps() {
        val dir = tempFolder.newFolder("data").toPath()
        Files.writeString(
            dir.resolve("demo.json"),
            """
            {
              "format": "one.aozora.darkhour.health-connect.sleep",
              "schemaVersion": 1,
              "exportedAt": "2026-01-10T12:00:00Z",
              "zoneId": "Europe/Riga",
              "startDate": "2026-01-01",
              "endDate": "2026-01-07",
              "sleep": [
                {
                  "startTime": "2026-01-01T00:00:00Z",
                  "startZoneOffset": "+02:00",
                  "endTime": "2026-01-01T08:00:00Z",
                  "endZoneOffset": "+02:00",
                  "stages": [],
                  "metadata": { "id": "s1", "dataOrigin": { "packageName": "com.example" } }
                }
              ]
            }
            """.trimIndent(),
            StandardCharsets.UTF_8,
        )
        Files.writeString(
            dir.resolve("demo.ground-truth.json"),
            """
            {
              "format": "one.aozora.darkhour.ground-truth",
              "schemaVersion": 1,
              "sourceFile": "demo.json",
              "annotationZone": "Europe/Riga",
              "interpolation": "linear",
              "defaultNightDurationHours": 8.0,
              "metadata": {
                "skillVersion": "1.0.0",
                "model": "Test Model",
                "createdAt": "2026-01-10"
              },
              "controlPoints": [
                { "date": "2026-01-01", "midpointHour": 6.0, "confidence": "high", "note": "start" },
                { "date": "2026-01-05", "midpointHour": 10.0, "nightDurationHours": 9.0, "confidence": "medium" },
                { "date": "2026-01-07", "midpointHour": 10.0, "confidence": "high" }
              ],
              "regimes": [
                { "startDate": "2026-01-03", "endDate": "2026-01-03", "kind": "gap", "scorable": false },
                { "startDate": "2026-01-06", "endDate": "2026-01-06", "kind": "ambiguous", "scorable": false, "note": "biphasic" }
              ]
            }
            """.trimIndent(),
            StandardCharsets.UTF_8,
        )

        assertTrue(GroundTruthFixtures.isAvailable(dir))
        val dataset = GroundTruthFixtures.load("demo", dir)

        assertEquals("demo", dataset.id)
        assertEquals(ZoneId.of("Europe/Riga"), dataset.annotationZone)
        assertEquals(1, dataset.records.size)
        assertEquals(3, dataset.controlPoints.size)
        assertEquals(2, dataset.regimes.size)
        assertEquals(
            GroundTruthMetadata(skillVersion = "1.0.0", model = "Test Model", createdAt = "2026-01-10"),
            dataset.metadata,
        )

        // 7 calendar days minus 1 GAP day (Jan 03) = 6 overlay days
        assertEquals(6, dataset.overlay.size)
        assertFalse(dataset.overlay.any { it.date == LocalDate.parse("2026-01-03") })

        val jan01 = dataset.overlay.single { it.date == LocalDate.parse("2026-01-01") }
        assertEquals(2.0, jan01.nightStartHour, 1e-9)
        assertEquals(10.0, jan01.nightEndHour, 1e-9)
        assertEquals(GroundTruthConfidence.HIGH, jan01.confidence)
        assertTrue(jan01.scorable)

        val jan05 = dataset.overlay.single { it.date == LocalDate.parse("2026-01-05") }
        assertEquals(5.5, jan05.nightStartHour, 1e-9)
        assertEquals(14.5, jan05.nightEndHour, 1e-9)
        assertEquals(GroundTruthConfidence.MEDIUM, jan05.confidence)
        assertTrue(jan05.scorable)

        val jan06 = dataset.overlay.single { it.date == LocalDate.parse("2026-01-06") }
        assertFalse(jan06.scorable)
        assertEquals(GroundTruthConfidence.MEDIUM, jan06.confidence)
    }

    @Test
    fun nonScorableOverlayDaysAreExcludedFromScoring() {
        val overlay = listOf(
            GroundTruthOverlayDay(LocalDate.parse("2026-01-01"), 2.0, 10.0, scorable = true),
            GroundTruthOverlayDay(LocalDate.parse("2026-01-02"), 3.0, 11.0, scorable = false),
            GroundTruthOverlayDay(LocalDate.parse("2026-01-03"), 4.0, 12.0, scorable = true),
        )
        val dataset = GroundTruthDataset("scorable-test", ZoneId.of("UTC"), emptyList(), overlay, emptyList())
        val prediction = listOf(
            GroundTruthPredictionDay(LocalDate.parse("2026-01-01"), 2.0, 10.0),
            // Large error on non-scorable day should not affect score.
            GroundTruthPredictionDay(LocalDate.parse("2026-01-02"), 15.0, 23.0),
            GroundTruthPredictionDay(LocalDate.parse("2026-01-03"), 4.0, 12.0),
        )

        val score = scoreAgainstGroundTruth(prediction, dataset)

        assertEquals(2, score.pairedDays)
        assertEquals(0.0, score.meanAbsolutePhaseErrorHours, 1e-9)
    }
}
