package one.aozora.darkhour.ui.export

import one.aozora.darkhour.ui.actogram.ActogramMetricsDefaults
import one.aozora.darkhour.ui.settings.MAX_IMAGE_EXPORT_ROW_HEIGHT_DP
import one.aozora.darkhour.ui.settings.MIN_IMAGE_EXPORT_ROW_HEIGHT_DP
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

internal data class ExportRectDp(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height
}

internal enum class ExportChartKind {
    PERIODOGRAM,
    YEARLY_TAU,
    WEEKDAY_SLEEP,
    MONTHLY_SLEEP,
    HOURLY_PROFILE,
    BEDTIME_SLEEP,
}

internal data class ExportChartSlot(
    val kind: ExportChartKind,
    val title: String,
    val rightLabel: String?,
    val containerRect: ExportRectDp,
    val chartRect: ExportRectDp,
)

internal data class ImageExportStatsLayout(
    val sectionTopDp: Float,
    val sectionHeaderYDp: Float,
    val metricRects: List<ExportRectDp>,
    val stagesCardRect: ExportRectDp?,
    val episodesCardRect: ExportRectDp?,
    val chartSlots: List<ExportChartSlot>,
    val omittedChartCount: Int = 0,
    val bottomDp: Float,
)

internal data class ImageExportLayout(
    val widthDp: Float,
    val density: Float,
    val widthPx: Int,
    val totalHeightPx: Int,
    val headerHeightDp: Float,
    val headerHeightPx: Int,
    val actogramTopDp: Float,
    val actogramTopPx: Int,
    val actogramHeightDp: Float,
    val actogramHeightPx: Int,
    val effectiveRowHeightDp: Float,
    val maxSelectableRowHeightDp: Float,
    val statsLayout: ImageExportStatsLayout?,
) {
    val actogramBottomPx: Int get() = actogramTopPx + actogramHeightPx
}

internal object ImageExportLayoutDefaults {
    const val WidthDp = 800f
    const val Density = 2f
    const val BandHeightPx = 512
    const val MaxTotalHeightPx = 32_000
    const val MinCompactRowHeightDp = 6f
    const val OuterPaddingDp = 20f
    const val HeaderTopPaddingDp = 16f
    const val HeaderBottomPaddingDp = 12f
    const val HeaderTitleBlockDp = 42f
    const val LegendRowHeightDp = 20f
    const val SectionGapDp = 16f
    const val GridGapDp = 12f
    const val MetricGridGapDp = 8f
    const val MetricCardHeightDp = 74f
    const val BreakdownCardHeightDp = 104f
    const val ChartHeaderHeightDp = 36f
    const val ChartCanvasHeightDp = 196f
    const val ChartCardHeightDp = ChartHeaderHeightDp + ChartCanvasHeightDp
    const val EmptyActogramHeightDp = 160f
}

internal fun computeImageExportLayout(
    content: ImageExportContent,
    legendLineCount: Int = 1,
    widthDp: Float = content.request.widthDp,
    density: Float = ImageExportLayoutDefaults.Density,
): ImageExportLayout {
    val safeLegendLines = legendLineCount.coerceAtLeast(1)
    val headerHeightDp = ImageExportLayoutDefaults.HeaderTopPaddingDp +
        ImageExportLayoutDefaults.HeaderTitleBlockDp +
        safeLegendLines * ImageExportLayoutDefaults.LegendRowHeightDp +
        ImageExportLayoutDefaults.HeaderBottomPaddingDp

    val statsOnlyHeightDp = content.stats?.let { stats ->
        computeImageExportStatsLayout(
            stats = stats,
            startTopDp = 0f,
            widthDp = widthDp,
        ).bottomDp
    } ?: 0f

    val rowCount = content.displayedRows.size
    val requestedRowHeightDp = content.displayOptions.rowHeightDp.coerceIn(
        MIN_IMAGE_EXPORT_ROW_HEIGHT_DP,
        MAX_IMAGE_EXPORT_ROW_HEIGHT_DP,
    )
    val bottomPaddingDp = if (content.stats == null) 12f else 0f

    val fixedOverheadDp = headerHeightDp +
        ActogramMetricsDefaults.AxisHeightDp +
        8f +
        bottomPaddingDp +
        statsOnlyHeightDp

    val maxSelectableRowHeightDp = if (!content.actogramLayout.hasRealData || rowCount <= 0) {
        MAX_IMAGE_EXPORT_ROW_HEIGHT_DP
    } else {
        maxSelectableExportRowHeightDp(
            rowCount = rowCount,
            fixedOverheadDp = fixedOverheadDp,
            density = density,
        )
    }

    val effectiveRowHeightDp = if (!content.actogramLayout.hasRealData || rowCount <= 0) {
        requestedRowHeightDp
    } else {
        val availableForRowsDp =
            (ImageExportLayoutDefaults.MaxTotalHeightPx / density - fixedOverheadDp).coerceAtLeast(1f)
        val rawRowsHeightDp = rowCount * requestedRowHeightDp
        if (rawRowsHeightDp <= availableForRowsDp) {
            requestedRowHeightDp
        } else {
            (availableForRowsDp / rowCount).coerceAtLeast(ImageExportLayoutDefaults.MinCompactRowHeightDp)
        }
    }

    val actogramHeightDp = if (!content.actogramLayout.hasRealData) {
        ImageExportLayoutDefaults.EmptyActogramHeightDp
    } else {
        ActogramMetricsDefaults.AxisHeightDp + rowCount * effectiveRowHeightDp + 8f
    }

    val actogramTopDp = headerHeightDp
    val statsLayout = content.stats?.let { stats ->
        computeImageExportStatsLayout(
            stats = stats,
            startTopDp = actogramTopDp + actogramHeightDp,
            widthDp = widthDp,
        )
    }

    val totalHeightDp = statsLayout?.bottomDp ?: (actogramTopDp + actogramHeightDp + bottomPaddingDp)
    val widthPx = (widthDp * density).roundToInt()
    val headerHeightPx = (headerHeightDp * density).roundToInt()
    val actogramTopPx = headerHeightPx
    val actogramHeightPx = (actogramHeightDp * density).roundToInt()
    val totalHeightPx = ceil(totalHeightDp * density).toInt().coerceAtLeast(headerHeightPx + actogramHeightPx)

    return ImageExportLayout(
        widthDp = widthDp,
        density = density,
        widthPx = widthPx,
        totalHeightPx = totalHeightPx,
        headerHeightDp = headerHeightDp,
        headerHeightPx = headerHeightPx,
        actogramTopDp = actogramTopDp,
        actogramTopPx = actogramTopPx,
        actogramHeightDp = actogramHeightDp,
        actogramHeightPx = actogramHeightPx,
        effectiveRowHeightDp = effectiveRowHeightDp,
        maxSelectableRowHeightDp = maxSelectableRowHeightDp,
        statsLayout = statsLayout,
    )
}

internal fun maxSelectableExportRowHeightDp(
    rowCount: Int,
    fixedOverheadDp: Float,
    density: Float = ImageExportLayoutDefaults.Density,
): Float {
    if (rowCount <= 0) return MAX_IMAGE_EXPORT_ROW_HEIGHT_DP
    val availableForRowsDp =
        (ImageExportLayoutDefaults.MaxTotalHeightPx / density - fixedOverheadDp).coerceAtLeast(0f)
    return floor(availableForRowsDp / rowCount)
        .coerceIn(MIN_IMAGE_EXPORT_ROW_HEIGHT_DP, MAX_IMAGE_EXPORT_ROW_HEIGHT_DP)
}

internal fun visibleActogramRowsForBand(
    rowCount: Int,
    actogramTopPx: Int,
    axisHeightPx: Float,
    rowHeightPx: Float,
    bandTopPx: Int,
    bandBottomPx: Int,
): IntRange {
    if (rowCount <= 0 || rowHeightPx <= 0f) return IntRange.EMPTY
    val rowsOriginPx = actogramTopPx + axisHeightPx
    val first = floor((bandTopPx - rowsOriginPx) / rowHeightPx).toInt().coerceIn(0, rowCount - 1)
    val last = ceil((bandBottomPx - rowsOriginPx) / rowHeightPx).toInt().coerceIn(first, rowCount - 1)
    return if (rowsOriginPx + first * rowHeightPx >= bandBottomPx ||
        rowsOriginPx + (last + 1) * rowHeightPx <= bandTopPx
    ) {
        IntRange.EMPTY
    } else {
        first..last
    }
}

internal fun computeImageExportStatsLayout(
    stats: ImageExportStatsSnapshot,
    startTopDp: Float,
    widthDp: Float,
    maxChartRows: Int? = null,
): ImageExportStatsLayout {
    val padding = ImageExportLayoutDefaults.OuterPaddingDp
    val gap = ImageExportLayoutDefaults.GridGapDp
    val contentWidth = widthDp - padding * 2f

    var cursorY = startTopDp + ImageExportLayoutDefaults.SectionGapDp
    val sectionHeaderY = cursorY
    cursorY += 24f

    // Summary metric cards: 6 columns on Standard/Wide, 3x2 on Narrow width
    val metricGap = ImageExportLayoutDefaults.MetricGridGapDp
    val maxMetricCols = if (widthDp < 700f) 3 else 6
    val metricCols = stats.metrics.size.coerceIn(1, maxMetricCols)
    val metricColWidth = (contentWidth - metricGap * (metricCols - 1)) / metricCols
    val metricHeight = ImageExportLayoutDefaults.MetricCardHeightDp
    val metricRects = stats.metrics.indices.map { index ->
        val col = index % metricCols
        val row = index / metricCols
        ExportRectDp(
            left = padding + col * (metricColWidth + metricGap),
            top = cursorY + row * (metricHeight + metricGap),
            width = metricColWidth,
            height = metricHeight,
        )
    }
    val metricRows = (stats.metrics.size + metricCols - 1) / metricCols
    if (metricRows > 0) {
        cursorY += metricRows * metricHeight + (metricRows - 1) * metricGap + gap
    }

    // Breakdown cards (Sleep stages + Sleep episodes per day) side-by-side in 2 columns
    val hasStages = stats.sleepStagesSummary != null
    val hasEpisodes = stats.sleepPatternSummary?.hasEpisodes == true
    val twoColWidth = (contentWidth - gap) / 2f
    val breakdownHeight = ImageExportLayoutDefaults.BreakdownCardHeightDp

    val stagesRect: ExportRectDp?
    val episodesRect: ExportRectDp?
    when {
        hasStages && hasEpisodes -> {
            stagesRect = ExportRectDp(padding, cursorY, twoColWidth, breakdownHeight)
            episodesRect = ExportRectDp(padding + twoColWidth + gap, cursorY, twoColWidth, breakdownHeight)
            cursorY += breakdownHeight + ImageExportLayoutDefaults.SectionGapDp
        }
        hasStages -> {
            stagesRect = ExportRectDp(padding, cursorY, contentWidth, breakdownHeight)
            episodesRect = null
            cursorY += breakdownHeight + ImageExportLayoutDefaults.SectionGapDp
        }
        hasEpisodes -> {
            stagesRect = null
            episodesRect = ExportRectDp(padding, cursorY, contentWidth, breakdownHeight)
            cursorY += breakdownHeight + ImageExportLayoutDefaults.SectionGapDp
        }
        else -> {
            stagesRect = null
            episodesRect = null
            cursorY += 4f
        }
    }

    // All 6 charts in a 2-column × 3-row grid
    val chartSpecs = listOf(
        Triple(
            ExportChartKind.PERIODOGRAM,
            "Periodogram",
            stats.periodogram.takeIf { it.points.isNotEmpty() }?.let {
                "Peak %.2f h".format(it.peakPeriod)
            },
        ),
        Triple(
            ExportChartKind.YEARLY_TAU,
            "Yearly tau",
            stats.yearlyTauSeries.takeIf { it.isNotEmpty() }?.let { series ->
                val minY = series.minOf { it.year }
                val maxY = series.maxOf { it.year }
                if (minY == maxY) minY.toString() else "$minY–$maxY"
            },
        ),
        Triple(
            ExportChartKind.WEEKDAY_SLEEP,
            "Sleep by day of week",
            stats.weekdaySleepBreakdown.takeIf { it.hasData }?.let { "Avg %.1f h".format(it.overallMeanHours) },
        ),
        Triple(
            ExportChartKind.MONTHLY_SLEEP,
            "Sleep by month",
            stats.monthlySleepBreakdown.takeIf { it.hasData }?.let { "Avg %.1f h".format(it.overallMeanHours) },
        ),
        Triple(
            ExportChartKind.HOURLY_PROFILE,
            "24-hour sleep profile",
            stats.hourlySleepProfile.takeIf { it.hasData }?.let {
                "Avg %d%%".format(it.overallMeanPercent.roundToInt())
            },
        ),
        Triple(
            ExportChartKind.BEDTIME_SLEEP,
            "Main sleep by bedtime",
            stats.bedtimeSleepBreakdown.takeIf { it.hasData }?.let { "Avg %.1f h".format(it.overallMeanHours) },
        ),
    )

    val chartCardHeight = ImageExportLayoutDefaults.ChartCardHeightDp
    val chartHeaderHeight = ImageExportLayoutDefaults.ChartHeaderHeightDp
    val chartCanvasHeight = ImageExportLayoutDefaults.ChartCanvasHeightDp

    val visibleSpecs = if (maxChartRows != null) {
        chartSpecs.take(maxChartRows.coerceAtLeast(0) * 2)
    } else {
        chartSpecs
    }
    val omittedChartCount = (chartSpecs.size - visibleSpecs.size).coerceAtLeast(0)

    val chartSlots = visibleSpecs.mapIndexed { index, spec ->
        val col = index % 2
        val row = index / 2
        val left = padding + col * (twoColWidth + gap)
        val top = cursorY + row * (chartCardHeight + gap)
        ExportChartSlot(
            kind = spec.first,
            title = spec.second,
            rightLabel = spec.third,
            containerRect = ExportRectDp(left, top, twoColWidth, chartCardHeight),
            chartRect = ExportRectDp(left, top + chartHeaderHeight, twoColWidth, chartCanvasHeight),
        )
    }

    val bottomPadding = if (omittedChartCount > 0) 8f else ImageExportLayoutDefaults.OuterPaddingDp
    if (visibleSpecs.isNotEmpty()) {
        val chartRows = (visibleSpecs.size + 1) / 2
        cursorY += chartRows * chartCardHeight + (chartRows - 1) * gap + bottomPadding
    } else {
        cursorY += bottomPadding
    }

    return ImageExportStatsLayout(
        sectionTopDp = startTopDp,
        sectionHeaderYDp = sectionHeaderY,
        metricRects = metricRects,
        stagesCardRect = stagesRect,
        episodesCardRect = episodesRect,
        chartSlots = chartSlots,
        omittedChartCount = omittedChartCount,
        bottomDp = cursorY,
    )
}
