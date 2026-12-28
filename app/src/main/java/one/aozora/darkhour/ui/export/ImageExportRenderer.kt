package one.aozora.darkhour.ui.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.ui.actogram.ActogramDrawPaints
import one.aozora.darkhour.ui.actogram.ActogramMetricsDefaults
import one.aozora.darkhour.ui.actogram.calculateActogramLabelWidthPx
import one.aozora.darkhour.ui.actogram.drawActogram
import one.aozora.darkhour.ui.actogram.isTauMode
import one.aozora.darkhour.ui.stats.StatsChartDrawResources
import one.aozora.darkhour.ui.stats.statsChartPalette
import one.aozora.darkhour.ui.theme.darkHourColorScheme
import one.aozora.darkhour.ui.theme.darkHourColors
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

private const val IMAGE_EXPORT_STREAM_BUFFER_BYTES = 64 * 1024

internal suspend fun exportImageToStream(
    displayRecords: List<SleepRecord>,
    analysisRecords: List<SleepRecord>,
    request: ImageExportRequest,
    destination: ImageExportDestination,
    outputStreamProvider: () -> OutputStream,
): ImageExportResult {
    val content = withContext(Dispatchers.Default) {
        buildImageExportContent(
            displayRecords = displayRecords,
            analysisRecords = analysisRecords,
            request = request,
        )
    }
    return withContext(Dispatchers.IO) {
        outputStreamProvider().use { output ->
            BufferedOutputStream(output, IMAGE_EXPORT_STREAM_BUFFER_BYTES).use { buffered ->
                renderImageExportPng(
                    content = content,
                    output = buffered,
                    destination = destination,
                )
            }
        }
    }
}

internal data class SharedImageExport(
    val file: File,
    val result: ImageExportResult,
)

internal suspend fun exportImageToShareFile(
    context: Context,
    displayRecords: List<SleepRecord>,
    analysisRecords: List<SleepRecord>,
    request: ImageExportRequest,
): SharedImageExport {
    val content = withContext(Dispatchers.Default) {
        buildImageExportContent(
            displayRecords = displayRecords,
            analysisRecords = analysisRecords,
            request = request,
        )
    }
    return withContext(Dispatchers.IO) {
        val fileName = suggestedImageExportFileName(
            range = request.range,
            includeStats = request.includeStats,
        )
        val target = prepareSharedImageExportFile(context, fileName)
        try {
            val rendered = BufferedOutputStream(
                FileOutputStream(target),
                IMAGE_EXPORT_STREAM_BUFFER_BYTES,
            ).use { buffered ->
                renderImageExportPng(
                    content = content,
                    output = buffered,
                    destination = ImageExportDestination.SHARE,
                )
            }
            SharedImageExport(file = target, result = rendered)
        } catch (throwable: Throwable) {
            runCatching { target.delete() }
            throw throwable
        }
    }
}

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
    val statsPalette = statsChartPalette(colorScheme, colors)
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
    val chartResources = StatsChartDrawResources(useSansSerif = true)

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
                                drawExportStatsChart(
                                    kind = slot.kind,
                                    stats = stats,
                                    palette = statsPalette,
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
    block: DrawScope.() -> Unit,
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
