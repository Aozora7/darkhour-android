package one.aozora.darkhour.ui.export

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.data.SleepExportRange
import one.aozora.darkhour.ui.DemoData
import one.aozora.darkhour.ui.actogram.ActogramColorMode
import one.aozora.darkhour.ui.actogram.ActogramDisplayOptions
import one.aozora.darkhour.ui.actogram.ActogramDisplayRow
import one.aozora.darkhour.data.settings.AppSettingsStore
import one.aozora.darkhour.ui.schedule.ScheduleEntry
import one.aozora.darkhour.ui.settings.AppSettings
import one.aozora.darkhour.ui.settings.ImageExportRangePreset
import one.aozora.darkhour.ui.settings.ImageExportSettings
import one.aozora.darkhour.ui.settings.ImageExportWidth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(AndroidJUnit4::class)
class ImageExportRendererInstrumentedTest {
    private val zoneId = ZoneId.of("UTC")

    private fun sampleSchedules(): List<ScheduleEntry> = listOf(
        ScheduleEntry(
            id = 1L,
            label = "Work",
            startTime = LocalTime.of(9, 0),
            endTime = LocalTime.of(17, 0),
            daysOfWeek = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY),
            color = 0xFF3FA9F5L,
            enabled = true,
        ),
    )

    @Test
    fun streamsActogramAndStatsPngInLightAndDarkThemesAcrossMultipleBands() = runBlocking {
        val endDate = DemoData.records.maxOf { it.dateOfSleep }.plusDays(1)
        val range = SleepExportRange(endDate.minusDays(29), endDate, zoneId)

        for (darkTheme in listOf(true, false)) {
            val request = ImageExportRequest(
                range = range,
                includeStats = true,
                includeForecast = true,
                includeSchedule = true,
                darkTheme = darkTheme,
                appVersionLabel = "Dark Hour 1.5.0",
                use24HourTime = true,
                settings = AppSettings(forecastDays = 3),
                displayOptions = ActogramDisplayOptions(
                    doublePlot = true,
                    colorMode = ActogramColorMode.STAGES,
                ),
                scheduleEntries = sampleSchedules(),
            )
            val content = buildImageExportContent(
                displayRecords = DemoData.records,
                analysisRecords = DemoData.records,
                request = request,
            )
            val output = ByteArrayOutputStream()
            val result = renderImageExportPng(
                content = content,
                output = output,
                destination = ImageExportDestination.SAVE_FILE,
                bandHeightPx = 128,
            )

            val pngBytes = output.toByteArray()
            assertTrue("PNG output should be non-empty", pngBytes.isNotEmpty())
            val bitmap = BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size)
            assertNotNull("Decoded bitmap should not be null", bitmap)
            try {
                assertEquals(result.widthPx, bitmap.width)
                assertEquals(result.heightPx, bitmap.height)
                assertTrue(result.includesStats)

                // Sample pixels across header, actogram, and stats sections to ensure distinct content rendered
                val distinctColors = mutableSetOf<Int>()
                val stepY = (bitmap.height / 60).coerceAtLeast(1)
                val stepX = (bitmap.width / 60).coerceAtLeast(1)
                var y = 0
                while (y < bitmap.height) {
                    var x = 0
                    while (x < bitmap.width) {
                        distinctColors += bitmap.getPixel(x, y)
                        x += stepX
                    }
                    y += stepY
                }
                assertTrue(
                    "Expected rich multi-color rendered PNG (darkTheme=$darkTheme), got ${distinctColors.size} colors",
                    distinctColors.size > 15,
                )
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun buildsFileProviderShareIntentForCachedPng() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val endDate = DemoData.records.maxOf { it.dateOfSleep }.plusDays(1)
        val request = ImageExportRequest(
            range = SleepExportRange(endDate.minusDays(14), endDate, zoneId),
            includeStats = false,
            includeForecast = false,
            includeSchedule = false,
            darkTheme = true,
            appVersionLabel = "Dark Hour 1.5.0",
            use24HourTime = true,
            settings = AppSettings(),
            displayOptions = ActogramDisplayOptions(),
            scheduleEntries = emptyList(),
        )
        val content = buildImageExportContent(DemoData.records, DemoData.records, request)
        val file = prepareSharedImageExportFile(context, "test-share.png")
        try {
            file.outputStream().use { stream ->
                renderImageExportPng(
                    content = content,
                    output = stream,
                    destination = ImageExportDestination.SHARE,
                )
            }
            assertTrue(file.exists() && file.length() > 100L)

            val chooserIntent = buildShareImageIntent(context, file)
            assertEquals(Intent.ACTION_CHOOSER, chooserIntent.action)
            @Suppress("DEPRECATION")
            val sendIntent = chooserIntent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
            assertNotNull(sendIntent)
            assertEquals(Intent.ACTION_SEND, sendIntent!!.action)
            assertEquals("image/png", sendIntent.type)
            assertTrue((sendIntent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0)
        } finally {
            cleanupSharedImageExports(context)
        }
    }

    @Test
    fun rendersGappedHistoryWithCollapsedDividerRowAndStatsIntoValidPng() = runBlocking {
        fun recordFor(date: LocalDate, id: Long): SleepRecord {
            val start = date.atTime(23, 0).toInstant(ZoneOffset.UTC)
            val end = date.plusDays(1).atTime(7, 0).toInstant(ZoneOffset.UTC)
            return SleepRecord(
                logId = id,
                dateOfSleep = date.plusDays(1),
                startTime = start,
                endTime = end,
                startZoneOffset = ZoneOffset.UTC,
                endZoneOffset = ZoneOffset.UTC,
                durationMs = 8 * 3_600_000L,
                durationHours = 8.0,
                minutesAsleep = 450,
                minutesAwake = 30,
                efficiency = 94,
                isMainSleep = true,
                sleepScore = 0.85,
                stages = null,
                stageData = emptyList(),
            )
        }

        val gappedRecords = buildList {
            for (d in 0L..9L) add(recordFor(LocalDate.of(2026, 1, 1).plusDays(d), d + 1))
            for (d in 0L..9L) add(recordFor(LocalDate.of(2026, 5, 1).plusDays(d), 100 + d))
        }
        val request = ImageExportRequest(
            range = SleepExportRange(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 5, 15), zoneId),
            includeStats = true,
            includeForecast = false,
            includeSchedule = true,
            darkTheme = false,
            appVersionLabel = "Dark Hour 1.5.1",
            use24HourTime = true,
            settings = AppSettings(),
            displayOptions = ActogramDisplayOptions(doublePlot = true),
            scheduleEntries = sampleSchedules(),
        )
        val content = buildImageExportContent(gappedRecords, gappedRecords, request)
        assertTrue(content.displayedRows.any { it is ActogramDisplayRow.Gap })

        val out = ByteArrayOutputStream()
        val result = renderImageExportPng(
            content = content,
            output = out,
            destination = ImageExportDestination.SAVE_FILE,
            bandHeightPx = 128,
        )
        val pngBytes = out.toByteArray()
        val bitmap = BitmapFactory.decodeByteArray(pngBytes, 0, pngBytes.size)
        assertNotNull(bitmap)
        try {
            assertEquals(result.widthPx, bitmap.width)
            assertEquals(result.heightPx, bitmap.height)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun rendersNarrowWidthWithStatsAndPersistsImageExportSettings() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = AppSettingsStore(context)
        val original = store.read()
        try {
            val updated = original.copy(
                imageExport = ImageExportSettings(
                    rowHeightDp = 12f,
                    width = ImageExportWidth.NARROW,
                    rangePreset = ImageExportRangePreset.ONE_YEAR,
                    includeStats = true,
                    includeForecast = false,
                    includeSchedule = true,
                    doublePlot = true,
                ),
            )
            store.write(updated)
            assertEquals(updated.imageExport, store.read().imageExport)
        } finally {
            store.write(original)
        }

        val endDate = DemoData.records.maxOf { it.dateOfSleep }.plusDays(1)
        val request = ImageExportRequest(
            range = SleepExportRange(endDate.minusDays(29), endDate, zoneId),
            includeStats = true,
            includeForecast = false,
            includeSchedule = false,
            darkTheme = true,
            appVersionLabel = "Dark Hour 1.5.1",
            use24HourTime = true,
            settings = AppSettings(),
            displayOptions = ActogramDisplayOptions(),
            scheduleEntries = emptyList(),
            widthDp = ImageExportWidth.NARROW.widthDp,
            rowHeightDp = 12f,
            doublePlot = true,
        )
        val content = buildImageExportContent(DemoData.records, DemoData.records, request)
        val out = ByteArrayOutputStream()
        val result = renderImageExportPng(
            content = content,
            output = out,
            destination = ImageExportDestination.SAVE_FILE,
        )
        assertEquals(1200, result.widthPx)
        val bitmap = BitmapFactory.decodeByteArray(out.toByteArray(), 0, out.size())
        assertNotNull(bitmap)
        try {
            assertEquals(1200, bitmap.width)
            assertEquals(result.heightPx, bitmap.height)
        } finally {
            bitmap.recycle()
        }
    }
}
