package one.aozora.darkhour.ui.export

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import one.aozora.darkhour.data.SleepExportRange
import one.aozora.darkhour.ui.DemoData
import one.aozora.darkhour.ui.actogram.ActogramColorMode
import one.aozora.darkhour.ui.actogram.ActogramDisplayOptions
import one.aozora.darkhour.ui.schedule.ScheduleEntry
import one.aozora.darkhour.ui.settings.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.ZoneId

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
}
