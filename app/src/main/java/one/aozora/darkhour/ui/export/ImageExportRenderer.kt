package one.aozora.darkhour.ui.export

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import one.aozora.darkhour.ui.actogram.ActogramDrawPaints
import one.aozora.darkhour.ui.actogram.ActogramMetricsDefaults
import one.aozora.darkhour.ui.actogram.calculateActogramLabelWidthPx
import one.aozora.darkhour.ui.actogram.drawActogram
import one.aozora.darkhour.ui.actogram.isTauMode
import one.aozora.darkhour.ui.stats.drawHourlySleepProfileContent
import one.aozora.darkhour.ui.stats.drawPeriodogramContent
import one.aozora.darkhour.ui.stats.drawSleepDurationBarsContent
import one.aozora.darkhour.ui.stats.drawTauYearContent
import one.aozora.darkhour.ui.theme.DarkHourColors
import one.aozora.darkhour.ui.theme.darkHourColorScheme
import one.aozora.darkhour.ui.theme.darkHourColors
import java.io.OutputStream

/**
 * Renders [ImageExportContent] in bounded horizontal bands into a single reusable offscreen
 * [Bitmap] and streams each scanline directly into [StreamingPngEncoder], keeping memory flat
 * even for multi-year actograms.
 */
internal suspend fun renderImageExportPng(
    content: ImageExportContent,
    output: OutputStream,
    destination: ImageExportDestination,
    widthDp: Float = ImageExportLayoutDefaults.WidthDp,
    densityScale: Float = ImageExportLayoutDefaults.Density,
    bandHeightPx: Int = ImageExportLayoutDefaults.BandHeightPx,
): ImageExportResult {
    val colorScheme = darkHourColorScheme(content.request.darkTheme)
    val colors = darkHourColors(content.request.darkTheme)
    val density = Density(density = densityScale, fontScale = 1f)
    val textPaints = ImageExportTextPaints()
    val actogramPaints = ActogramDrawPaints()

    val legendEntries = buildHeaderLegendEntries(content, colors)
    val legendMaxWidthPx = (widthDp - ImageExportLayoutDefaults.OuterPaddingDp * 2f) * densityScale
    val legendLines = layoutHeaderLegendLines(
        entries = legendEntries,
        maxWidthPx = legendMaxWidthPx,
        density = densityScale,
        paint = textPaints.regular,
    )

    val layout = computeImageExportLayout(
        content = content,
        legendLineCount = legendLines.size,
        widthDp = widthDp,
        density = densityScale,
    )

    val rowHeightPx = layout.effectiveRowHeightDp * densityScale
    val axisHeightPx = ActogramMetricsDefaults.AxisHeightDp * densityScale
    val labelWidthPx = calculateActogramLabelWidthPx(
        labels = content.displayedLabels,
        rowHeightPx = rowHeightPx,
        density = densityScale,
        showDateLabels = content.displayOptions.showDateLabels,
        tauMode = isTauMode(content.actogramLayout.rowHours),
        useIsoDateTime = content.request.settings.useIsoDateTime,
    )

    val actualBandHeight = bandHeightPx.coerceIn(64, layout.totalHeightPx)
    val bandBitmap = Bitmap.createBitmap(layout.widthPx, actualBandHeight, Bitmap.Config.ARGB_8888)
    val rowPixels = IntArray(layout.widthPx)
    val drawScope = CanvasDrawScope()
    val chartResources = ChartDrawResources()

    try {
        StreamingPngEncoder(
            output = output,
            width = layout.widthPx,
            height = layout.totalHeightPx,
        ).use { encoder ->
            encoder.writeHeader()
            var bandTopPx = 0
            while (bandTopPx < layout.totalHeightPx) {
                currentCoroutineContext().ensureActive()
                val currentBandHeight = minOf(actualBandHeight, layout.totalHeightPx - bandTopPx)
                val bandBottomPx = bandTopPx + currentBandHeight
                val androidCanvas = AndroidCanvas(bandBitmap)
                androidCanvas.drawColor(colorScheme.surface.toArgb())

                // 1. Header & legend section
                if (bandTopPx < layout.headerHeightPx) {
                    drawSectionInBand(
                        androidCanvas = androidCanvas,
                        drawScope = drawScope,
                        density = density,
                        leftPx = 0f,
                        topPx = 0f,
                        widthPx = layout.widthPx.toFloat(),
                        heightPx = layout.headerHeightPx.toFloat(),
                        bandTopPx = bandTopPx,
                    ) {
                        drawExportHeader(
                            content = content,
                            legendLines = legendLines,
                            headerHeightDp = layout.headerHeightDp,
                            colorScheme = colorScheme,
                            paints = textPaints,
                        )
                    }
                }

                // 2. Actogram section (streamed strictly for rows overlapping this band)
                if (bandBottomPx > layout.actogramTopPx && bandTopPx < layout.actogramBottomPx) {
                    val visibleRows = visibleActogramRowsForBand(
                        rowCount = content.displayedRows.size,
                        actogramTopPx = layout.actogramTopPx,
                        axisHeightPx = axisHeightPx,
                        rowHeightPx = rowHeightPx,
                        bandTopPx = bandTopPx,
                        bandBottomPx = bandBottomPx,
                    )
                    drawSectionInBand(
                        androidCanvas = androidCanvas,
                        drawScope = drawScope,
                        density = density,
                        leftPx = 0f,
                        topPx = layout.actogramTopPx.toFloat(),
                        widthPx = layout.widthPx.toFloat(),
                        heightPx = layout.actogramHeightPx.toFloat(),
                        bandTopPx = bandTopPx,
                    ) {
                        drawActogram(
                            layout = content.actogramLayout,
                            displayedRows = content.displayedRows,
                            displayedLabels = content.displayedLabels,
                            visibleRows = visibleRows,
                            verticalScrollOffset = 0f,
                            rowHeightDp = layout.effectiveRowHeightDp,
                            options = content.displayOptions,
                            selection = null,
                            use24HourTime = content.request.use24HourTime,
                            useIsoDateTime = content.request.settings.useIsoDateTime,
                            labelWidth = labelWidthPx,
                            reservedLeftAxisPx = 0f,
                            colors = colors,
                            paints = actogramPaints,
                            dayHighlights = content.request.settings.dayHighlights,
                            showCurrentTimeIndicator = false,
                        )
                    }
                }

                // 3. Optional multi-column statistics section
                val stats = content.stats
                val statsLayout = layout.statsLayout
                if (stats != null && statsLayout != null) {
                    val statsTopPx = (statsLayout.sectionTopDp * densityScale).toInt()
                    if (bandBottomPx > statsTopPx) {
                        val bandTopDp = bandTopPx / densityScale
                        val bandBottomDp = bandBottomPx / densityScale
                        drawSectionInBand(
                            androidCanvas = androidCanvas,
                            drawScope = drawScope,
                            density = density,
                            leftPx = 0f,
                            topPx = 0f,
                            widthPx = layout.widthPx.toFloat(),
                            heightPx = layout.totalHeightPx.toFloat(),
                            bandTopPx = bandTopPx,
                        ) {
                            drawExportStatsChrome(
                                stats = stats,
                                statsLayout = statsLayout,
                                bandTopDp = bandTopDp,
                                bandBottomDp = bandBottomDp,
                                colorScheme = colorScheme,
                                colors = colors,
                                paints = textPaints,
                            )
                        }

                        // Draw each overlapping chart in its exact local DrawScope coordinates
                        statsLayout.chartSlots.forEach { slot ->
                            val rect = slot.chartRect
                            if (rect.bottom < bandTopDp || rect.top > bandBottomDp) return@forEach
                            drawSectionInBand(
                                androidCanvas = androidCanvas,
                                drawScope = drawScope,
                                density = density,
                                leftPx = rect.left * densityScale,
                                topPx = rect.top * densityScale,
                                widthPx = rect.width * densityScale,
                                heightPx = rect.height * densityScale,
                                bandTopPx = bandTopPx,
                            ) {
                                drawStatsChartSlot(
                                    kind = slot.kind,
                                    stats = stats,
                                    colorScheme = colorScheme,
                                    colors = colors,
                                    resources = chartResources,
                                )
                            }
                        }
                    }
                }

                // Stream this band's pixels directly into the PNG encoder one scanline at a time
                for (y in 0 until currentBandHeight) {
                    bandBitmap.getPixels(rowPixels, 0, layout.widthPx, 0, y, layout.widthPx, 1)
                    encoder.writeArgbRow(rowPixels)
                }

                bandTopPx = bandBottomPx
            }
            encoder.finish()
        }
    } finally {
        bandBitmap.recycle()
    }

    return ImageExportResult(
        widthPx = layout.widthPx,
        heightPx = layout.totalHeightPx,
        recordCount = content.recordCount,
        includesStats = content.stats != null,
        destination = destination,
    )
}

private inline fun drawSectionInBand(
    androidCanvas: AndroidCanvas,
    drawScope: CanvasDrawScope,
    density: Density,
    leftPx: Float,
    topPx: Float,
    widthPx: Float,
    heightPx: Float,
    bandTopPx: Int,
    block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit,
) {
    val saveCount = androidCanvas.save()
    try {
        androidCanvas.translate(leftPx, topPx - bandTopPx.toFloat())
        androidCanvas.clipRect(0f, 0f, widthPx, heightPx)
        drawScope.draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = ComposeCanvas(androidCanvas),
            size = Size(widthPx, heightPx),
            block = block,
        )
    } finally {
        androidCanvas.restoreToCount(saveCount)
    }
}

private class ChartDrawResources {
    val path1 = Path()
    val path2 = Path()
    val path3 = Path()
    val path4 = Path()
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.SANS_SERIF
    }
    val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val dashed10 = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
    val dashed8 = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawStatsChartSlot(
    kind: ExportChartKind,
    stats: ImageExportStatsSnapshot,
    colorScheme: ColorScheme,
    colors: DarkHourColors,
    resources: ChartDrawResources,
) {
    val gridColor = colorScheme.outline.copy(alpha = 0.2f)
    val labelColor = colorScheme.onSurfaceVariant
    val referenceColor = labelColor.copy(alpha = 0.5f)
    when (kind) {
        ExportChartKind.PERIODOGRAM -> drawPeriodogramContent(
            result = stats.periodogram,
            gridColor = gridColor,
            labelColor = labelColor,
            thresholdColor = colors.chartThreshold,
            peakColor = colors.circadianForecast,
            seriesColor = colors.chartTeal,
            peakDotOuterColor = colors.chartPeakDotOuter,
            linePath = resources.path1,
            fillPath = resources.path2,
            labelPaint = resources.paint,
            dashedLineEffect = resources.dashed10,
            dashedPeakEffect = resources.dashed8,
        )
        ExportChartKind.YEARLY_TAU -> {
            val nonEmpty = stats.yearlyTauSeries.filter { it.points.isNotEmpty() }.sortedByDescending { it.year }
            val minYear = nonEmpty.minOfOrNull { it.year } ?: 0
            val maxYear = nonEmpty.maxOfOrNull { it.year } ?: 0
            drawTauYearContent(
                nonEmptySeries = nonEmpty,
                colorYearRange = minYear..maxYear,
                gridColor = gridColor,
                labelColor = labelColor,
                referenceColor = labelColor.copy(alpha = 0.45f),
                seasonBandColor = colorScheme.surfaceContainerHigh,
                yearStops = colors.tauYearStops,
                seriesPath = resources.path1,
                textPaint = resources.paint,
                titlePaint = resources.boldPaint,
                dashedRefEffect = resources.dashed8,
            )
        }
        ExportChartKind.WEEKDAY_SLEEP -> drawSleepDurationBarsContent(
            breakdown = stats.weekdaySleepBreakdown,
            gridColor = gridColor,
            labelColor = labelColor,
            referenceColor = referenceColor,
            mainFallbackColor = colors.chartTeal,
            deepColor = colors.sleepDeep,
            remColor = colors.sleepRem,
            lightColor = colors.sleepLight,
            napColor = colors.circadianForecast,
            textPaint = resources.paint,
            titlePaint = resources.boldPaint,
            dashedEffect = resources.dashed8,
        )
        ExportChartKind.MONTHLY_SLEEP -> drawSleepDurationBarsContent(
            breakdown = stats.monthlySleepBreakdown,
            gridColor = gridColor,
            labelColor = labelColor,
            referenceColor = referenceColor,
            mainFallbackColor = colors.chartTeal,
            deepColor = colors.sleepDeep,
            remColor = colors.sleepRem,
            lightColor = colors.sleepLight,
            napColor = colors.circadianForecast,
            textPaint = resources.paint,
            titlePaint = resources.boldPaint,
            dashedEffect = resources.dashed8,
        )
        ExportChartKind.HOURLY_PROFILE -> drawHourlySleepProfileContent(
            profile = stats.hourlySleepProfile,
            gridColor = gridColor,
            labelColor = labelColor,
            referenceColor = referenceColor,
            weekdayColor = colors.chartTeal,
            weekendColor = colors.circadianForecast,
            dotOuterColor = colors.chartPeakDotOuter,
            weekdayLine = resources.path1,
            weekdayFill = resources.path2,
            weekendLine = resources.path3,
            weekendFill = resources.path4,
            dashedEffect = resources.dashed8,
            textPaint = resources.paint,
            titlePaint = resources.boldPaint,
        )
        ExportChartKind.BEDTIME_SLEEP -> drawSleepDurationBarsContent(
            breakdown = stats.bedtimeSleepBreakdown,
            gridColor = gridColor,
            labelColor = labelColor,
            referenceColor = referenceColor,
            mainFallbackColor = colors.chartTeal,
            deepColor = colors.sleepDeep,
            remColor = colors.sleepRem,
            lightColor = colors.sleepLight,
            napColor = colors.circadianForecast,
            textPaint = resources.paint,
            titlePaint = resources.boldPaint,
            dashedEffect = resources.dashed8,
        )
    }
}
