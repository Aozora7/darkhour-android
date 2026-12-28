package one.aozora.darkhour.ui.export

import android.graphics.Canvas as AndroidCanvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import one.aozora.darkhour.core.model.SleepRecord
import one.aozora.darkhour.data.SleepExportRange
import one.aozora.darkhour.ui.actogram.ActogramDisplayRow
import one.aozora.darkhour.ui.actogram.ActogramDrawPaints
import one.aozora.darkhour.ui.actogram.ActogramMetricsDefaults
import one.aozora.darkhour.ui.actogram.ActogramOrder
import one.aozora.darkhour.ui.actogram.calculateActogramLabelWidthPx
import one.aozora.darkhour.ui.actogram.drawActogram
import one.aozora.darkhour.ui.actogram.isTauMode
import one.aozora.darkhour.ui.stats.StatsChartDrawResources
import one.aozora.darkhour.ui.stats.StatsChartPalette
import one.aozora.darkhour.ui.stats.statsChartPalette
import one.aozora.darkhour.ui.theme.DarkHourColors
import one.aozora.darkhour.ui.theme.darkHourColorScheme
import one.aozora.darkhour.ui.theme.darkHourColors
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal const val PREVIEW_MIN_ROWS = 7
internal const val PREVIEW_MAX_BUDGET_ROWS = 72
internal const val PREVIEW_STATS_MAX_CHART_ROWS = 1
private const val PREVIEW_RENDER_DENSITY = 1f
private val PREVIEW_CUT_HEIGHT = 24.dp

internal data class ImageExportPreviewSummary(
    val estimatedWidthPx: Int,
    val estimatedHeightPx: Int,
    val isEstimatedRange: Boolean,
    val maxSelectableRowHeightDp: Float,
)

internal data class PreviewSourceSelection(
    val records: List<SleepRecord>,
    val isEstimatedRange: Boolean,
)

internal data class PreviewRowSlice(
    val headCount: Int,
    val tailCount: Int,
    val omittedRowCount: Int,
) {
    val isCut: Boolean get() = omittedRowCount > 0
}

/**
 * Computes how many actogram rows should be rendered in the preview so that empty vertical
 * space in the preview viewport is filled with real rows rather than blank margins.
 */
internal fun computePreviewRowBudget(
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    imageWidthDp: Float,
    fixedImageHeightDp: Float,
    rowHeightDp: Float,
    totalRows: Int,
    hasStatsCut: Boolean,
    cutHeightDp: Float = PREVIEW_CUT_HEIGHT.value,
): Int {
    if (totalRows <= 0 || rowHeightDp <= 0f) return 0
    if (viewportWidthDp <= 0f || viewportHeightDp <= 0f || imageWidthDp <= 0f) {
        return PREVIEW_MIN_ROWS.coerceAtMost(totalRows)
    }

    val widthScale = viewportWidthDp / imageWidthDp
    val statsCutDp = if (hasStatsCut) cutHeightDp else 0f
    val availableWithoutRowCutDp = ((viewportHeightDp - statsCutDp).coerceAtLeast(1f)) / widthScale
    if (fixedImageHeightDp + totalRows * rowHeightDp <= availableWithoutRowCutDp) {
        return totalRows
    }

    val totalCutsDp = cutHeightDp + statsCutDp
    val availableImageHeightDp = ((viewportHeightDp - totalCutsDp).coerceAtLeast(1f)) / widthScale
    val remainingForRowsDp = (availableImageHeightDp - fixedImageHeightDp).coerceAtLeast(0f)
    val fitRows = floor(remainingForRowsDp / rowHeightDp).toInt()
    val maxAllowed = minOf(totalRows, PREVIEW_MAX_BUDGET_ROWS)
    val minAllowed = minOf(PREVIEW_MIN_ROWS, maxAllowed)
    return fitRows.coerceIn(minAllowed, maxAllowed)
}

internal fun computePreviewRowSlice(
    rows: List<ActogramDisplayRow>,
    order: ActogramOrder,
    maxRows: Int = PREVIEW_MIN_ROWS,
): PreviewRowSlice {
    val budget = maxRows.coerceAtLeast(PREVIEW_MIN_ROWS)
    if (rows.size <= budget) {
        return PreviewRowSlice(headCount = rows.size, tailCount = 0, omittedRowCount = 0)
    }

    val forecastEdgeCount = when (order) {
        ActogramOrder.NEWEST_FIRST -> rows.takeWhile { it.isForecastOnlyRow() }.size
        ActogramOrder.OLDEST_FIRST -> rows.takeLastWhile { it.isForecastOnlyRow() }.size
    }
    val preferredPrimary = maxOf((budget * 3) / 5, forecastEdgeCount + 2).coerceAtMost(budget - 2)
    val preferredSecondary = (budget - preferredPrimary).coerceAtLeast(2)
    val headCount = if (order == ActogramOrder.NEWEST_FIRST) preferredPrimary else preferredSecondary
    val tailCount = if (order == ActogramOrder.NEWEST_FIRST) preferredSecondary else preferredPrimary
    if (headCount + tailCount >= rows.size) {
        return PreviewRowSlice(headCount = rows.size, tailCount = 0, omittedRowCount = 0)
    }

    val omitted = rows.subList(headCount, rows.size - tailCount)
    val omittedCount = omitted.sumOf { row ->
        when (row) {
            is ActogramDisplayRow.Gap -> row.omittedRowCount
            else -> 1
        }
    }
    return PreviewRowSlice(
        headCount = headCount,
        tailCount = tailCount,
        omittedRowCount = omittedCount,
    )
}

private fun ActogramDisplayRow.isForecastOnlyRow(): Boolean {
    val data = this as? ActogramDisplayRow.Data ?: return false
    return data.row.sleeps.isEmpty() && data.row.overlays.any { !it.isGap && it.isForecast }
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
    val isEstimatedRange: Boolean,
    val originalRequestRange: SleepExportRange,
)

private data class RenderedExportPreview(
    val topBitmap: ImageBitmap,
    val bottomBitmap: ImageBitmap?,
    val omittedRowCount: Int,
    val omittedChartCount: Int,
    val isTauMode: Boolean,
    val colors: DarkHourColors,
    val statsSurfaceColor: Color,
    val statsLineColor: Color,
    val statsTextColor: Color,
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
    viewportWidthDp: Float,
    viewportHeightDp: Float,
    availableHistoryDays: Int,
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

    val estimatedRowCount = if (prepared.isEstimatedRange) {
        if (prepared.originalRequestRange.startDate != LocalDate.ofEpochDay(0)) {
            val requestedDays = (
                ChronoUnit.DAYS.between(
                    prepared.originalRequestRange.startDate,
                    prepared.originalRequestRange.endDate,
                ) + 1
                ).coerceAtLeast(1L).toInt()
            maxOf(adjustedFull.displayedRows.size, requestedDays)
        } else {
            maxOf(adjustedFull.displayedRows.size, availableHistoryDays)
        }
    } else {
        adjustedFull.displayedRows.size
    }

    val fullStatsHeightDp = adjustedFull.stats?.let { stats ->
        computeImageExportStatsLayout(stats = stats, startTopDp = 0f, widthDp = widthDp).bottomDp
    } ?: 0f
    val fullFixedOverheadDp = fullLayout.headerHeightDp +
        ActogramMetricsDefaults.AxisHeightDp +
        8f +
        (if (adjustedFull.stats == null) 12f else 0f) +
        fullStatsHeightDp
    val maxSelectableRowHeightDp = if (!adjustedFull.actogramLayout.hasRealData) {
        fullLayout.maxSelectableRowHeightDp
    } else {
        maxSelectableExportRowHeightDp(
            rowCount = estimatedRowCount,
            fixedOverheadDp = fullFixedOverheadDp,
            density = ImageExportLayoutDefaults.Density,
        )
    }

    val estimatedHeightPx = if (prepared.isEstimatedRange && estimatedRowCount > adjustedFull.displayedRows.size) {
        val extraRows = estimatedRowCount - adjustedFull.displayedRows.size
        val clampedRowHeightDp = fullLayout.effectiveRowHeightDp.coerceAtMost(maxSelectableRowHeightDp)
        val deltaPx = ceil(extraRows * clampedRowHeightDp * ImageExportLayoutDefaults.Density).toInt()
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
    val previewBaseLayout = computeImageExportLayout(
        content = adjustedFull,
        legendLineCount = previewLegendLines.size,
        widthDp = widthDp,
        density = PREVIEW_RENDER_DENSITY,
    )

    val density = Density(density = PREVIEW_RENDER_DENSITY, fontScale = 1f)
    val widthPx = previewBaseLayout.widthPx.coerceAtLeast(1)
    val headerHeightDp = previewBaseLayout.headerHeightDp
    val headerHeightPx = previewBaseLayout.headerHeightPx
    val axisHeightDp = ActogramMetricsDefaults.AxisHeightDp
    val axisHeightPx = axisHeightDp * PREVIEW_RENDER_DENSITY
    val effectiveRowHeightDp = previewBaseLayout.effectiveRowHeightDp
    val rowHeightPx = effectiveRowHeightDp * PREVIEW_RENDER_DENSITY
    val tauMode = isTauMode(adjustedFull.actogramLayout.rowHours)
    val labelWidthPx = calculateActogramLabelWidthPx(
        labels = adjustedFull.displayedLabels,
        rowHeightPx = rowHeightPx,
        density = PREVIEW_RENDER_DENSITY,
        showDateLabels = adjustedFull.displayOptions.showDateLabels,
        tauMode = tauMode,
        useIsoDateTime = adjustedFull.request.settings.useIsoDateTime,
    )

    val previewStatsProbe = adjustedFull.stats?.let { stats ->
        computeImageExportStatsLayout(
            stats = stats,
            startTopDp = 0f,
            widthDp = widthDp,
            maxChartRows = PREVIEW_STATS_MAX_CHART_ROWS,
        )
    }
    val previewStatsHeightDp = previewStatsProbe?.bottomDp ?: 0f
    val omittedChartCount = previewStatsProbe?.omittedChartCount ?: 0

    val fixedImageHeightDp = headerHeightDp + axisHeightDp + 8f + previewStatsHeightDp
    val rowBudget = computePreviewRowBudget(
        viewportWidthDp = viewportWidthDp,
        viewportHeightDp = viewportHeightDp,
        imageWidthDp = widthDp,
        fixedImageHeightDp = fixedImageHeightDp,
        rowHeightDp = effectiveRowHeightDp,
        totalRows = adjustedFull.displayedRows.size,
        hasStatsCut = omittedChartCount > 0,
    )
    val slice = computePreviewRowSlice(
        rows = adjustedFull.displayedRows,
        order = adjustedFull.displayOptions.order,
        maxRows = rowBudget,
    )

    val drawScope = CanvasDrawScope()
    val summary = ImageExportPreviewSummary(
        estimatedWidthPx = fullLayout.widthPx,
        estimatedHeightPx = estimatedHeightPx,
        isEstimatedRange = prepared.isEstimatedRange,
        maxSelectableRowHeightDp = maxSelectableRowHeightDp,
    )

    if (!slice.isCut || !adjustedFull.actogramLayout.hasRealData) {
        val actogramHeightDp = previewBaseLayout.actogramHeightDp
        val actogramHeightPx = previewBaseLayout.actogramHeightPx
        val truncatedStatsLayout = adjustedFull.stats?.let { stats ->
            computeImageExportStatsLayout(
                stats = stats,
                startTopDp = headerHeightDp + actogramHeightDp,
                widthDp = widthDp,
                maxChartRows = PREVIEW_STATS_MAX_CHART_ROWS,
            )
        }
        val totalHeightPx = truncatedStatsLayout?.let {
            ceil(it.bottomDp * PREVIEW_RENDER_DENSITY).toInt()
        } ?: (headerHeightPx + actogramHeightPx + ceil(12f * PREVIEW_RENDER_DENSITY).toInt())

        val fullBitmap = createBitmap(
            width = widthPx,
            height = totalHeightPx.coerceAtLeast(1),
        )
        val canvas = AndroidCanvas(fullBitmap)
        canvas.drawColor(colorScheme.surface.toArgb())

        drawPreviewRegion(
            androidCanvas = canvas,
            drawScope = drawScope,
            density = density,
            leftPx = 0f,
            topPx = 0f,
            widthPx = widthPx.toFloat(),
            heightPx = headerHeightPx.toFloat(),
        ) {
            drawExportHeader(
                content = adjustedFull,
                legendLines = previewLegendLines,
                headerHeightDp = headerHeightDp,
                colorScheme = colorScheme,
                paints = textPaints,
            )
        }

        drawPreviewRegion(
            androidCanvas = canvas,
            drawScope = drawScope,
            density = density,
            leftPx = 0f,
            topPx = previewBaseLayout.actogramTopPx.toFloat(),
            widthPx = widthPx.toFloat(),
            heightPx = actogramHeightPx.toFloat(),
        ) {
            drawActogram(
                layout = adjustedFull.actogramLayout,
                displayedRows = adjustedFull.displayedRows,
                displayedLabels = adjustedFull.displayedLabels,
                visibleRows = adjustedFull.displayedRows.indices,
                verticalScrollOffset = 0f,
                rowHeightDp = effectiveRowHeightDp,
                options = adjustedFull.displayOptions,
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

        val stats = adjustedFull.stats
        if (stats != null && truncatedStatsLayout != null) {
            drawPreviewStatsIntoCanvas(
                canvas = canvas,
                drawScope = drawScope,
                density = density,
                widthPx = widthPx,
                totalHeightPx = totalHeightPx,
                stats = stats,
                statsLayout = truncatedStatsLayout,
                colorScheme = colorScheme,
                colors = colors,
                statsPalette = statsPalette,
                textPaints = textPaints,
                chartResources = chartResources,
            )
        }

        return RenderedExportPreview(
            topBitmap = fullBitmap.asImageBitmap(),
            bottomBitmap = null,
            omittedRowCount = 0,
            omittedChartCount = omittedChartCount,
            isTauMode = tauMode,
            colors = colors,
            statsSurfaceColor = colorScheme.surface,
            statsLineColor = colorScheme.outlineVariant,
            statsTextColor = colorScheme.onSurfaceVariant,
            summary = summary,
        )
    }

    // Two-slice rendering so the middle actogram cut divider renders at crisp native UI scale
    val topActogramHeightPx = ceil(axisHeightPx + slice.headCount * rowHeightPx).toInt()
    val topBitmapHeightPx = (headerHeightPx + topActogramHeightPx).coerceAtLeast(1)
    val topBitmap = createBitmap(width = widthPx, height = topBitmapHeightPx)
    val topCanvas = AndroidCanvas(topBitmap)
    topCanvas.drawColor(colorScheme.surface.toArgb())

    drawPreviewRegion(
        androidCanvas = topCanvas,
        drawScope = drawScope,
        density = density,
        leftPx = 0f,
        topPx = 0f,
        widthPx = widthPx.toFloat(),
        heightPx = headerHeightPx.toFloat(),
    ) {
        drawExportHeader(
            content = adjustedFull,
            legendLines = previewLegendLines,
            headerHeightDp = headerHeightDp,
            colorScheme = colorScheme,
            paints = textPaints,
        )
    }

    drawPreviewRegion(
        androidCanvas = topCanvas,
        drawScope = drawScope,
        density = density,
        leftPx = 0f,
        topPx = headerHeightPx.toFloat(),
        widthPx = widthPx.toFloat(),
        heightPx = topActogramHeightPx.toFloat(),
    ) {
        drawActogram(
            layout = adjustedFull.actogramLayout,
            displayedRows = adjustedFull.displayedRows,
            displayedLabels = adjustedFull.displayedLabels,
            visibleRows = 0 until slice.headCount,
            verticalScrollOffset = 0f,
            rowHeightDp = effectiveRowHeightDp,
            options = adjustedFull.displayOptions,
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

    val totalRows = adjustedFull.displayedRows.size
    val bottomRowsStart = totalRows - slice.tailCount
    val bottomActogramRowsDp = slice.tailCount * effectiveRowHeightDp + 8f
    val bottomActogramRowsPx = ceil(bottomActogramRowsDp * PREVIEW_RENDER_DENSITY).toInt()
    val bottomStatsLayout = adjustedFull.stats?.let { stats ->
        computeImageExportStatsLayout(
            stats = stats,
            startTopDp = bottomActogramRowsDp,
            widthDp = widthDp,
            maxChartRows = PREVIEW_STATS_MAX_CHART_ROWS,
        )
    }
    val bottomBitmapHeightPx = bottomStatsLayout?.let {
        ceil(it.bottomDp * PREVIEW_RENDER_DENSITY).toInt()
    } ?: bottomActogramRowsPx
    val safeBottomHeightPx = bottomBitmapHeightPx.coerceAtLeast(1)
    val bottomBitmap = createBitmap(width = widthPx, height = safeBottomHeightPx)
    val bottomCanvas = AndroidCanvas(bottomBitmap)
    bottomCanvas.drawColor(colors.actogramBackground.toArgb())

    // Shift canvas up by axisHeightPx so row bottomRowsStart aligns flush at y = 0 without a duplicate hour axis
    val saveCount = bottomCanvas.save()
    try {
        bottomCanvas.clipRect(0f, 0f, widthPx.toFloat(), bottomActogramRowsPx.toFloat())
        bottomCanvas.translate(0f, -axisHeightPx)
        drawScope.draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = ComposeCanvas(bottomCanvas),
            size = Size(widthPx.toFloat(), axisHeightPx + bottomActogramRowsPx),
        ) {
            drawActogram(
                layout = adjustedFull.actogramLayout,
                displayedRows = adjustedFull.displayedRows,
                displayedLabels = adjustedFull.displayedLabels,
                visibleRows = bottomRowsStart until totalRows,
                verticalScrollOffset = bottomRowsStart * rowHeightPx,
                rowHeightDp = effectiveRowHeightDp,
                options = adjustedFull.displayOptions,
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
    } finally {
        bottomCanvas.restoreToCount(saveCount)
    }

    val stats = adjustedFull.stats
    if (stats != null && bottomStatsLayout != null) {
        drawPreviewStatsIntoCanvas(
            canvas = bottomCanvas,
            drawScope = drawScope,
            density = density,
            widthPx = widthPx,
            totalHeightPx = safeBottomHeightPx,
            stats = stats,
            statsLayout = bottomStatsLayout,
            colorScheme = colorScheme,
            colors = colors,
            statsPalette = statsPalette,
            textPaints = textPaints,
            chartResources = chartResources,
        )
    }

    return RenderedExportPreview(
        topBitmap = topBitmap.asImageBitmap(),
        bottomBitmap = bottomBitmap.asImageBitmap(),
        omittedRowCount = slice.omittedRowCount,
        omittedChartCount = omittedChartCount,
        isTauMode = tauMode,
        colors = colors,
        statsSurfaceColor = colorScheme.surface,
        statsLineColor = colorScheme.outlineVariant,
        statsTextColor = colorScheme.onSurfaceVariant,
        summary = summary,
    )
}

private fun drawPreviewStatsIntoCanvas(
    canvas: AndroidCanvas,
    drawScope: CanvasDrawScope,
    density: Density,
    widthPx: Int,
    totalHeightPx: Int,
    stats: ImageExportStatsSnapshot,
    statsLayout: ImageExportStatsLayout,
    colorScheme: ColorScheme,
    colors: DarkHourColors,
    statsPalette: StatsChartPalette,
    textPaints: ImageExportTextPaints,
    chartResources: StatsChartDrawResources,
) {
    drawPreviewRegion(
        androidCanvas = canvas,
        drawScope = drawScope,
        density = density,
        leftPx = 0f,
        topPx = 0f,
        widthPx = widthPx.toFloat(),
        heightPx = totalHeightPx.toFloat(),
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
            androidCanvas = canvas,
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
    availableHistoryDays: Int,
    request: ImageExportRequest,
    onSummaryChange: (ImageExportPreviewSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    var prepared by remember { mutableStateOf<PreparedPreviewContent?>(null) }
    var preview by remember { mutableStateOf<RenderedExportPreview?>(null) }
    var isPreparing by remember { mutableStateOf(true) }
    var isRendering by remember { mutableStateOf(false) }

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
        isPreparing = true
        try {
            val selection = selectPreviewSourceRecords(
                loadedRecords = loadedRecords,
                allLoadedRecords = allLoadedRecords,
                request = request,
            )
            prepared = withContext(Dispatchers.Default) {
                preparePreviewContent(selection, request)
            }
        } finally {
            isPreparing = false
        }
    }

    LaunchedEffect(preview?.summary) {
        preview?.summary?.let(onSummaryChange)
    }

    val isLoading = preview == null || isPreparing || isRendering

    Surface(
        modifier = modifier.testTag("image_export_preview"),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(8.dp),
                contentAlignment = Alignment.Center,
            ) {
                val viewportWidthDp = maxWidth.value.roundToInt().coerceAtLeast(1)
                val viewportHeightDp = maxHeight.value.roundToInt().coerceAtLeast(1)

                // Fast bitmap redraw when viewport, rowHeightDp, widthDp, doublePlot, or theme changes
                LaunchedEffect(
                    prepared,
                    request.widthDp,
                    request.rowHeightDp,
                    request.doublePlot,
                    request.darkTheme,
                    viewportWidthDp,
                    viewportHeightDp,
                    availableHistoryDays,
                ) {
                    val currentPrepared = prepared ?: return@LaunchedEffect
                    isRendering = true
                    try {
                        preview = withContext(Dispatchers.Default) {
                            renderPreparedPreview(
                                prepared = currentPrepared,
                                widthDp = request.widthDp,
                                rowHeightDp = request.rowHeightDp,
                                doublePlot = request.doublePlot,
                                darkTheme = request.darkTheme,
                                viewportWidthDp = viewportWidthDp.toFloat(),
                                viewportHeightDp = viewportHeightDp.toFloat(),
                                availableHistoryDays = availableHistoryDays,
                            )
                        }
                    } finally {
                        isRendering = false
                    }
                }

                val rendered = preview
                if (rendered == null) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .size(28.dp)
                            .testTag("image_export_preview_loading"),
                    )
                } else {
                    val density = LocalDensity.current
                    val hasActogramCut = rendered.bottomBitmap != null && rendered.omittedRowCount > 0
                    val hasStatsCut = rendered.omittedChartCount > 0
                    val cutCount = (if (hasActogramCut) 1 else 0) + (if (hasStatsCut) 1 else 0)
                    val cutHeightPx = with(density) { PREVIEW_CUT_HEIGHT.toPx() }
                    val availableWidthPx = constraints.maxWidth.toFloat().coerceAtLeast(1f)
                    val availableHeightPx = (constraints.maxHeight.toFloat() - cutCount * cutHeightPx)
                        .coerceAtLeast(1f)
                    val imageWidthPx = rendered.topBitmap.width.toFloat().coerceAtLeast(1f)
                    val totalImageHeightPx = (
                        rendered.topBitmap.height + (rendered.bottomBitmap?.height ?: 0)
                        ).toFloat().coerceAtLeast(1f)
                    val scale = minOf(
                        availableWidthPx / imageWidthPx,
                        availableHeightPx / totalImageHeightPx,
                    )
                    val displayWidthDp = with(density) { (imageWidthPx * scale).toDp() }
                    val topHeightDp = with(density) { (rendered.topBitmap.height * scale).toDp() }
                    val bottomHeightDp = rendered.bottomBitmap?.let {
                        with(density) { (it.height * scale).toDp() }
                    }

                    Column(
                        modifier = Modifier
                            .width(displayWidthDp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(rendered.colors.actogramBackground),
                    ) {
                        Image(
                            bitmap = rendered.topBitmap,
                            contentDescription = "Export image preview",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(topHeightDp),
                        )
                        if (hasActogramCut && bottomHeightDp != null) {
                            val rowUnit = when {
                                rendered.isTauMode && rendered.omittedRowCount == 1 -> "row"
                                rendered.isTauMode -> "rows"
                                rendered.omittedRowCount == 1 -> "day"
                                else -> "days"
                            }
                            PreviewCutDivider(
                                label = "%,d %s omitted".format(rendered.omittedRowCount, rowUnit),
                                backgroundColor = rendered.colors.actogramBackground,
                                lineColor = rendered.colors.actogramGridMajor,
                                textColor = rendered.colors.actogramAxisText,
                                testTag = "image_export_preview_cut",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(PREVIEW_CUT_HEIGHT),
                            )
                            Image(
                                bitmap = rendered.bottomBitmap,
                                contentDescription = null,
                                contentScale = ContentScale.FillBounds,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(bottomHeightDp),
                            )
                        }
                        if (hasStatsCut) {
                            val chartUnit = if (rendered.omittedChartCount == 1) "chart" else "charts"
                            PreviewCutDivider(
                                label = "%,d more %s".format(rendered.omittedChartCount, chartUnit),
                                backgroundColor = rendered.statsSurfaceColor,
                                lineColor = rendered.statsLineColor,
                                textColor = rendered.statsTextColor,
                                testTag = "image_export_preview_stats_cut",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(PREVIEW_CUT_HEIGHT),
                            )
                        }
                    }
                }
            }

            preview?.summary?.let { summary ->
                val prefix = if (summary.isEstimatedRange) "~" else ""
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                    border = BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                    ),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .testTag("image_export_preview_dimensions"),
                ) {
                    Text(
                        text = "$prefix${summary.estimatedWidthPx} × %,d px".format(summary.estimatedHeightPx),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }

            if (preview != null && isLoading) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.22f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        ),
                        modifier = Modifier.testTag("image_export_preview_loading"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(
                                text = "Updating preview…",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.dp)
                        .align(Alignment.TopCenter),
                )
            }
        }
    }
}

@Composable
private fun PreviewCutDivider(
    label: String,
    backgroundColor: Color,
    lineColor: Color,
    textColor: Color,
    testTag: String,
    modifier: Modifier = Modifier,
) {
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f) }

    Box(
        modifier = modifier
            .background(backgroundColor)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val y = size.height / 2f
            drawLine(
                color = lineColor.copy(alpha = 0.7f),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dashEffect,
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .background(backgroundColor)
                .padding(horizontal = 8.dp),
        )
    }
}
