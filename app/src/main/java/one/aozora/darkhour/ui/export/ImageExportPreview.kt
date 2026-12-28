package one.aozora.darkhour.ui.export

import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.ui.actogram.ActogramDisplayRow
import one.aozora.darkhour.ui.actogram.ActogramDrawPaints
import one.aozora.darkhour.ui.actogram.ActogramOrder
import one.aozora.darkhour.ui.actogram.calculateActogramLabelWidthPx
import one.aozora.darkhour.ui.actogram.drawActogram
import one.aozora.darkhour.ui.actogram.isTauMode
import one.aozora.darkhour.ui.actogram.label
import one.aozora.darkhour.ui.stats.StatsChartDrawResources
import one.aozora.darkhour.ui.stats.statsChartPalette
import one.aozora.darkhour.ui.theme.darkHourColorScheme
import one.aozora.darkhour.ui.theme.darkHourColors
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil

private const val PREVIEW_MAX_ROWS = 9
private const val PREVIEW_HEAD_ROWS = 4
private const val PREVIEW_TAIL_ROWS = 3
private const val PREVIEW_RENDER_DENSITY = 1f

internal data class ImageExportPreviewSummary(
    val estimatedWidthPx: Int,
    val estimatedHeightPx: Int,
    val isEstimatedRange: Boolean,
    val isHeightCompacted: Boolean,
)

internal data class PreviewSourceSelection(
    val records: List<SleepRecord>,
    val isEstimatedRange: Boolean,
)

internal fun samplePreviewDisplayRows(
    rows: List<ActogramDisplayRow>,
    order: ActogramOrder,
    maxRows: Int = PREVIEW_MAX_ROWS,
): List<ActogramDisplayRow> {
    if (rows.size <= maxRows) return rows

    val forecastEdgeCount = when (order) {
        ActogramOrder.NEWEST_FIRST -> rows.takeWhile { it.isForecastOnlyRow() }.size
        ActogramOrder.OLDEST_FIRST -> rows.takeLastWhile { it.isForecastOnlyRow() }.size
    }
    val headCount = when (order) {
        ActogramOrder.NEWEST_FIRST -> maxOf(PREVIEW_HEAD_ROWS, (forecastEdgeCount + 2).coerceAtMost(6))
        ActogramOrder.OLDEST_FIRST -> PREVIEW_TAIL_ROWS
    }
    val tailCount = when (order) {
        ActogramOrder.NEWEST_FIRST -> PREVIEW_TAIL_ROWS
        ActogramOrder.OLDEST_FIRST -> maxOf(PREVIEW_HEAD_ROWS, (forecastEdgeCount + 2).coerceAtMost(6))
    }
    if (headCount + tailCount + 1 >= rows.size) return rows

    val omitted = rows.subList(headCount, rows.size - tailCount)
    val omittedCount = omitted.sumOf { row ->
        when (row) {
            is ActogramDisplayRow.Gap -> row.omittedRowCount
            else -> 1
        }
    }
    val firstOmitted = omitted.first()
    val lastOmitted = omitted.last()
    val minDate = minOf(firstOmitted.date, lastOmitted.date)
    val maxDate = maxOf(firstOmitted.date, lastOmitted.date)

    val divider = ActogramDisplayRow.Gap(
        omittedRowCount = omittedCount,
        firstOmittedDate = minDate,
        lastOmittedDate = maxDate,
        startTime = firstOmitted.startTime,
        date = minDate,
    )
    return rows.take(headCount) + divider + rows.takeLast(tailCount)
}

private fun ActogramDisplayRow.isForecastOnlyRow(): Boolean {
    val data = this as? ActogramDisplayRow.Data ?: return false
    return data.row.sleeps.isEmpty() && data.row.overlays.any { !it.isGap && it.isForecast }
}

internal fun buildPreviewExportContent(
    fullContent: ImageExportContent,
    maxRows: Int = PREVIEW_MAX_ROWS,
): ImageExportContent {
    val sampledRows = samplePreviewDisplayRows(
        rows = fullContent.displayedRows,
        order = fullContent.displayOptions.order,
        maxRows = maxRows,
    )
    if (sampledRows.size == fullContent.displayedRows.size) return fullContent
    val sampledLabels = sampledRows.map { row ->
        row.label(
            rowHours = fullContent.actogramLayout.rowHours,
            zoneOffset = fullContent.actogramLayout.zoneOffset,
            use24HourTime = fullContent.request.use24HourTime,
            useIsoDateTime = fullContent.request.settings.useIsoDateTime,
        )
    }
    return fullContent.copy(
        displayedRows = sampledRows,
        displayedLabels = sampledLabels,
    )
}

internal fun selectPreviewSourceRecords(
    loadedRecords: List<SleepRecord>,
    allLoadedRecords: List<SleepRecord>?,
    request: ImageExportRequest,
): PreviewSourceSelection {
    val candidate = allLoadedRecords?.takeIf { it.isNotEmpty() } ?: loadedRecords
    val inRange = candidate.filterByExportRange(request.range)
    val requestedStart = request.range.startDate
    val oldestLoadedDate = candidate.minOfOrNull {
        it.startTime.atZone(request.range.zoneId).toLocalDate()
    }
    val extendsBeyondLoaded = allLoadedRecords == null && (
        requestedStart == LocalDate.ofEpochDay(0) ||
            (oldestLoadedDate != null && requestedStart.isBefore(oldestLoadedDate.minusDays(2)))
        )

    return if (inRange.isNotEmpty()) {
        PreviewSourceSelection(records = inRange, isEstimatedRange = extendsBeyondLoaded)
    } else if (candidate.isNotEmpty() && extendsBeyondLoaded) {
        PreviewSourceSelection(records = candidate, isEstimatedRange = true)
    } else {
        PreviewSourceSelection(records = emptyList(), isEstimatedRange = false)
    }
}

private data class PreparedPreviewContent(
    val fullContent: ImageExportContent,
    val sampledContent: ImageExportContent,
    val isEstimatedRange: Boolean,
    val originalRequestRange: one.aozora.darkhour.data.SleepExportRange,
)

private data class RenderedExportPreview(
    val bitmap: ImageBitmap,
    val summary: ImageExportPreviewSummary,
)

private fun preparePreviewContent(
    source: PreviewSourceSelection,
    request: ImageExportRequest,
): PreparedPreviewContent {
    val previewRequest = if (source.isEstimatedRange && source.records.isNotEmpty()) {
        val inRangeCount = source.records.filterByExportRange(request.range).size
        if (inRangeCount == 0) {
            val minDate = source.records.minOf { it.startTime.atZone(request.range.zoneId).toLocalDate() }
            val maxDate = source.records.maxOf { it.endTime.atZone(request.range.zoneId).toLocalDate() }
            request.copy(
                range = request.range.copy(
                    startDate = minDate,
                    endDate = maxOf(minDate, maxDate),
                ),
            )
        } else {
            request
        }
    } else {
        request
    }

    val fullContent = buildImageExportContent(
        displayRecords = source.records,
        analysisRecords = source.records,
        request = previewRequest,
    )
    return PreparedPreviewContent(
        fullContent = fullContent,
        sampledContent = buildPreviewExportContent(fullContent),
        isEstimatedRange = source.isEstimatedRange,
        originalRequestRange = request.range,
    )
}

private fun renderPreparedPreview(
    prepared: PreparedPreviewContent,
    widthDp: Float,
    rowHeightDp: Float,
    doublePlot: Boolean,
    darkTheme: Boolean,
): RenderedExportPreview {
    val adjustedFull = prepared.fullContent.copy(
        request = prepared.fullContent.request.copy(
            widthDp = widthDp,
            rowHeightDp = rowHeightDp,
            doublePlot = doublePlot,
            darkTheme = darkTheme,
        ),
        displayOptions = prepared.fullContent.displayOptions.copy(
            rowHeightDp = rowHeightDp,
            doublePlot = doublePlot,
        ),
    )
    val sampledContent = prepared.sampledContent.copy(
        request = adjustedFull.request,
        displayOptions = adjustedFull.displayOptions,
    )

    val colorScheme = darkHourColorScheme(darkTheme)
    val colors = darkHourColors(darkTheme)
    val statsPalette = statsChartPalette(colorScheme, colors)
    val textPaints = ImageExportTextPaints()
    val actogramPaints = ActogramDrawPaints()
    val chartResources = StatsChartDrawResources()

    val legendEntries = buildHeaderLegendEntries(adjustedFull, colors)
    val fullLegendLines = layoutHeaderLegendLines(
        entries = legendEntries,
        maxWidthPx = (widthDp - ImageExportLayoutDefaults.OuterPaddingDp * 2f) *
            ImageExportLayoutDefaults.Density,
        density = ImageExportLayoutDefaults.Density,
        paint = textPaints.regular,
    )
    val fullLayout = computeImageExportLayout(
        content = adjustedFull,
        legendLineCount = fullLegendLines.size,
        widthDp = widthDp,
        density = ImageExportLayoutDefaults.Density,
    )

    val estimatedHeightPx = if (
        prepared.isEstimatedRange &&
        prepared.originalRequestRange.startDate != LocalDate.ofEpochDay(0)
    ) {
        val requestedDays = (
            ChronoUnit.DAYS.between(
                prepared.originalRequestRange.startDate,
                prepared.originalRequestRange.endDate,
            ) + 1
            ).coerceAtLeast(1L).toInt()
        val extraRows = (requestedDays - adjustedFull.displayedRows.size).coerceAtLeast(0)
        val deltaPx = ceil(extraRows * fullLayout.effectiveRowHeightDp * ImageExportLayoutDefaults.Density).toInt()
        (fullLayout.totalHeightPx + deltaPx).coerceAtMost(ImageExportLayoutDefaults.MaxTotalHeightPx)
    } else {
        fullLayout.totalHeightPx
    }

    val previewLegendLines = layoutHeaderLegendLines(
        entries = legendEntries,
        maxWidthPx = (widthDp - ImageExportLayoutDefaults.OuterPaddingDp * 2f) *
            PREVIEW_RENDER_DENSITY,
        density = PREVIEW_RENDER_DENSITY,
        paint = textPaints.regular,
    )
    val previewLayout = computeImageExportLayout(
        content = sampledContent,
        legendLineCount = previewLegendLines.size,
        widthDp = widthDp,
        density = PREVIEW_RENDER_DENSITY,
    )

    val density = Density(density = PREVIEW_RENDER_DENSITY, fontScale = 1f)
    val rowHeightPx = previewLayout.effectiveRowHeightDp * PREVIEW_RENDER_DENSITY
    val labelWidthPx = calculateActogramLabelWidthPx(
        labels = sampledContent.displayedLabels,
        rowHeightPx = rowHeightPx,
        density = PREVIEW_RENDER_DENSITY,
        showDateLabels = sampledContent.displayOptions.showDateLabels,
        tauMode = isTauMode(sampledContent.actogramLayout.rowHours),
        useIsoDateTime = adjustedFull.request.settings.useIsoDateTime,
    )

    val bitmap = createBitmap(
        width = previewLayout.widthPx.coerceAtLeast(1),
        height = previewLayout.totalHeightPx.coerceAtLeast(1),
    )
    val androidCanvas = AndroidCanvas(bitmap)
    androidCanvas.drawColor(colorScheme.surface.toArgb())
    val drawScope = CanvasDrawScope()

    drawPreviewRegion(
        androidCanvas = androidCanvas,
        drawScope = drawScope,
        density = density,
        leftPx = 0f,
        topPx = 0f,
        widthPx = previewLayout.widthPx.toFloat(),
        heightPx = previewLayout.headerHeightPx.toFloat(),
    ) {
        drawExportHeader(
            content = sampledContent,
            legendLines = previewLegendLines,
            headerHeightDp = previewLayout.headerHeightDp,
            colorScheme = colorScheme,
            paints = textPaints,
        )
    }

    drawPreviewRegion(
        androidCanvas = androidCanvas,
        drawScope = drawScope,
        density = density,
        leftPx = 0f,
        topPx = previewLayout.actogramTopPx.toFloat(),
        widthPx = previewLayout.widthPx.toFloat(),
        heightPx = previewLayout.actogramHeightPx.toFloat(),
    ) {
        drawActogram(
            layout = sampledContent.actogramLayout,
            displayedRows = sampledContent.displayedRows,
            displayedLabels = sampledContent.displayedLabels,
            visibleRows = sampledContent.displayedRows.indices,
            verticalScrollOffset = 0f,
            rowHeightDp = previewLayout.effectiveRowHeightDp,
            options = sampledContent.displayOptions,
            selection = null,
            use24HourTime = adjustedFull.request.use24HourTime,
            useIsoDateTime = adjustedFull.request.settings.useIsoDateTime,
            labelWidth = labelWidthPx,
            reservedLeftAxisPx = 0f,
            colors = colors,
            paints = actogramPaints,
            dayHighlights = adjustedFull.request.settings.dayHighlights,
            showCurrentTimeIndicator = false,
        )
    }

    val stats = sampledContent.stats
    val statsLayout = previewLayout.statsLayout
    if (stats != null && statsLayout != null) {
        drawPreviewRegion(
            androidCanvas = androidCanvas,
            drawScope = drawScope,
            density = density,
            leftPx = 0f,
            topPx = 0f,
            widthPx = previewLayout.widthPx.toFloat(),
            heightPx = previewLayout.totalHeightPx.toFloat(),
        ) {
            drawExportStatsChrome(
                stats = stats,
                statsLayout = statsLayout,
                bandTopDp = statsLayout.sectionTopDp,
                bandBottomDp = statsLayout.bottomDp,
                colorScheme = colorScheme,
                colors = colors,
                paints = textPaints,
            )
        }
        statsLayout.chartSlots.forEach { slot ->
            val rect = slot.chartRect
            drawPreviewRegion(
                androidCanvas = androidCanvas,
                drawScope = drawScope,
                density = density,
                leftPx = rect.left * PREVIEW_RENDER_DENSITY,
                topPx = rect.top * PREVIEW_RENDER_DENSITY,
                widthPx = rect.width * PREVIEW_RENDER_DENSITY,
                heightPx = rect.height * PREVIEW_RENDER_DENSITY,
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

    return RenderedExportPreview(
        bitmap = bitmap.asImageBitmap(),
        summary = ImageExportPreviewSummary(
            estimatedWidthPx = fullLayout.widthPx,
            estimatedHeightPx = estimatedHeightPx,
            isEstimatedRange = prepared.isEstimatedRange,
            isHeightCompacted = fullLayout.isHeightCompacted,
        ),
    )
}

private inline fun drawPreviewRegion(
    androidCanvas: AndroidCanvas,
    drawScope: CanvasDrawScope,
    density: Density,
    leftPx: Float,
    topPx: Float,
    widthPx: Float,
    heightPx: Float,
    block: DrawScope.() -> Unit,
) {
    val saveCount = androidCanvas.save()
    try {
        androidCanvas.translate(leftPx, topPx)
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

@Composable
internal fun ImageExportPreviewPane(
    loadedRecords: List<SleepRecord>,
    allLoadedRecords: List<SleepRecord>?,
    request: ImageExportRequest,
    modifier: Modifier = Modifier,
) {
    var prepared by remember { mutableStateOf<PreparedPreviewContent?>(null) }
    var preview by remember { mutableStateOf<RenderedExportPreview?>(null) }

    // Heavy circadian/stats analysis runs only when data/range/stats/forecast/schedule change
    LaunchedEffect(
        loadedRecords,
        allLoadedRecords,
        request.range,
        request.includeStats,
        request.includeForecast,
        request.includeSchedule,
        request.settings.circadianAlgorithmId,
        request.settings.includeNaps,
        request.settings.forecastDays,
        request.settings.useIsoDateTime,
        request.use24HourTime,
        request.displayOptions.timeScale,
        request.displayOptions.customHours,
        request.displayOptions.order,
        request.displayOptions.showCircadianOverlay,
        request.displayOptions.colorMode,
        request.displayOptions.showDateLabels,
        request.scheduleEntries,
    ) {
        val selection = selectPreviewSourceRecords(
            loadedRecords = loadedRecords,
            allLoadedRecords = allLoadedRecords,
            request = request,
        )
        prepared = withContext(Dispatchers.Default) {
            preparePreviewContent(selection, request)
        }
    }

    // Fast bitmap redraw when rowHeightDp, widthDp, doublePlot, or theme changes
    LaunchedEffect(
        prepared,
        request.widthDp,
        request.rowHeightDp,
        request.doublePlot,
        request.darkTheme,
    ) {
        val currentPrepared = prepared ?: return@LaunchedEffect
        preview = withContext(Dispatchers.Default) {
            renderPreparedPreview(
                prepared = currentPrepared,
                widthDp = request.widthDp,
                rowHeightDp = request.rowHeightDp,
                doublePlot = request.doublePlot,
                darkTheme = request.darkTheme,
            )
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .testTag("image_export_preview"),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLowest,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                val rendered = preview
                if (rendered == null) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                } else {
                    Image(
                        bitmap = rendered.bitmap,
                        contentDescription = "Export image preview",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerLow),
                    )
                }
            }
        }

        val summary = preview?.summary
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (summary == null) {
                    "Rendering preview…"
                } else {
                    val prefix = if (summary.isEstimatedRange) "~" else ""
                    val compacted = if (summary.isHeightCompacted) " · Auto-compacted" else ""
                    "$prefix${summary.estimatedWidthPx} × %,d px$compacted".format(summary.estimatedHeightPx)
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("image_export_preview_dimensions"),
            )
            if (summary?.isEstimatedRange == true) {
                Text(
                    text = "Sample from loaded data",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
