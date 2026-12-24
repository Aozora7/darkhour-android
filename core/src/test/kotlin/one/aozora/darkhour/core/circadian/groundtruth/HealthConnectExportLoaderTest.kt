package one.aozora.darkhour.core.circadian.groundtruth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.time.LocalDate
import java.time.ZoneOffset

class HealthConnectExportLoaderTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun loadsStagesAndConsolidatesOverlappingDuplicates() {
        val file = tempFolder.newFile("sample.json").toPath()
        Files.writeString(
            file,
            """
            {
              "format": "one.aozora.darkhour.health-connect.sleep",
              "schemaVersion": 1,
              "exportedAt": "2026-05-01T12:00:00Z",
              "zoneId": "Europe/Riga",
              "startDate": "2026-04-30",
              "endDate": "2026-05-01",
              "sleep": [
                {
                  "startTime": "2026-04-30T21:00:00Z",
                  "startZoneOffset": "+03:00",
                  "endTime": "2026-05-01T05:00:00Z",
                  "endZoneOffset": "+03:00",
                  "stages": [
                    { "startTime": "2026-04-30T21:00:00Z", "endTime": "2026-04-30T21:30:00Z", "stage": 1 },
                    { "startTime": "2026-04-30T21:30:00Z", "endTime": "2026-04-30T23:30:00Z", "stage": 5 },
                    { "startTime": "2026-04-30T23:30:00Z", "endTime": "2026-05-01T03:00:00Z", "stage": 4 },
                    { "startTime": "2026-05-01T03:00:00Z", "endTime": "2026-05-01T05:00:00Z", "stage": 6 }
                  ],
                  "metadata": {
                    "id": "fitbit-1",
                    "dataOrigin": { "packageName": "com.fitbit.FitbitMobile" },
                    "lastModifiedTime": "2026-05-01T06:00:00Z",
                    "recordingMethod": 2
                  }
                },
                {
                  "startTime": "2026-04-30T21:00:00Z",
                  "startZoneOffset": "+03:00",
                  "endTime": "2026-05-01T05:00:00Z",
                  "endZoneOffset": "+03:00",
                  "stages": [
                    { "startTime": "2026-04-30T21:00:00Z", "endTime": "2026-05-01T05:00:00Z", "stage": 2 }
                  ],
                  "metadata": {
                    "id": "darkhour-import-1",
                    "dataOrigin": { "packageName": "one.aozora.darkhour" },
                    "lastModifiedTime": "2026-05-01T07:00:00Z",
                    "recordingMethod": 0
                  }
                }
              ]
            }
            """.trimIndent(),
            StandardCharsets.UTF_8,
        )

        val loaded = HealthConnectExportLoader.load(file)

        assertEquals(2, loaded.rawSessionCount)
        assertEquals(1, loaded.analysisRecords.size)
        val record = loaded.analysisRecords.single()
        assertEquals(LocalDate.parse("2026-05-01"), record.dateOfSleep)
        assertEquals(ZoneOffset.ofHours(3), record.startZoneOffset)
        assertEquals(8.0, record.durationHours, 1e-6)
        assertTrue(record.isMainSleep)
        assertEquals(30, record.minutesAwake)
        assertEquals(450, record.minutesAsleep)
        val stages = checkNotNull(record.stages)
        assertEquals(120, stages.deep)
        assertEquals(210, stages.light)
        assertEquals(120, stages.rem)
        assertEquals(30, stages.wake)
        assertNotNull(record.sleepScore)
    }
}
