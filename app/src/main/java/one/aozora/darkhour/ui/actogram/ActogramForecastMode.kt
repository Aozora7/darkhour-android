package one.aozora.darkhour.ui.actogram

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import one.aozora.darkhour.ui.settings.MAX_FORECAST_DAYS
import one.aozora.darkhour.ui.theme.DarkHourTheme
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.min

internal object ActogramForecastDefaults {
    const val PullThresholdDp = 72f
    const val PullResistanceFactor = 0.6f
    const val OvershootResistanceFactor = 0.25f
    const val MaxIndicatorFraction = 1.4f
    const val EntryPeekRows = 3
    const val EntryPeekDurationMillis = 260
}

internal data class ActogramScrollAnchor(
    val rowStartTime: Instant,
    val subRowOffsetPx: Float,
)

internal fun pullToForecastResistance(
    rawPullPx: Float,
    thresholdPx: Float,
): Float {
    if (rawPullPx <= 0f || thresholdPx <= 0f) return 0f
    val linear = rawPullPx * ActogramForecastDefaults.PullResistanceFactor
    val damped = if (linear <= thresholdPx) {
        linear
    } else {
        thresholdPx + (linear - thresholdPx) * ActogramForecastDefaults.OvershootResistanceFactor
    }
    return damped.coerceAtMost(thresholdPx * ActogramForecastDefaults.MaxIndicatorFraction)
}

@Stable
internal class PullToForecastState(
    initialThresholdPx: Float = 1f,
) {
    var rawPullPx by mutableFloatStateOf(0f)
        private set

    var thresholdPx by mutableFloatStateOf(initialThresholdPx.coerceAtLeast(1f))

    val effectivePullPx: Float
        get() = pullToForecastResistance(rawPullPx, thresholdPx)

    val progress: Float
        get() = (effectivePullPx / thresholdPx).coerceIn(0f, 1f)

    val isThresholdReached: Boolean
        get() = effectivePullPx >= thresholdPx

    val isPulling: Boolean
        get() = rawPullPx > 0.5f

    fun updateRawPull(value: Float) {
        rawPullPx = value.coerceAtLeast(0f)
    }

    fun reset() {
        rawPullPx = 0f
    }

    fun onPreScrollDelta(
        availableY: Float,
        order: ActogramOrder,
        enabled: Boolean,
        isUserInput: Boolean,
    ): Float {
        if (!enabled || !isUserInput || rawPullPx <= 0f) return 0f
        val pullSign = pullDirectionSign(order)
        val pullDelta = availableY * pullSign
        if (pullDelta >= 0f) return 0f
        val unwind = min(rawPullPx, -pullDelta)
        rawPullPx = (rawPullPx - unwind).coerceAtLeast(0f)
        return -unwind * pullSign
    }

    fun onPostScrollDelta(
        availableY: Float,
        order: ActogramOrder,
        enabled: Boolean,
        isUserInput: Boolean,
        onPullStarted: () -> Unit = {},
    ): Float {
        if (!enabled || !isUserInput) return 0f
        val pullSign = pullDirectionSign(order)
        val pullDelta = availableY * pullSign
        if (pullDelta <= 0f) return 0f
        onPullStarted()
        rawPullPx += pullDelta
        return availableY
    }

    fun consumeRelease(enabled: Boolean): Boolean {
        if (rawPullPx <= 0f) return false
        return enabled && isThresholdReached
    }

    fun createNestedScrollConnection(
        currentOrder: () -> ActogramOrder,
        currentEnabled: () -> Boolean,
        onCancelSnapBack: () -> Unit,
        onRelease: (triggered: Boolean) -> Unit,
    ): NestedScrollConnection = object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            val consumedY = onPreScrollDelta(
                availableY = available.y,
                order = currentOrder(),
                enabled = currentEnabled(),
                isUserInput = source == NestedScrollSource.UserInput,
            )
            return if (consumedY == 0f) Offset.Zero else Offset(0f, consumedY)
        }

        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            val consumedY = onPostScrollDelta(
                availableY = available.y,
                order = currentOrder(),
                enabled = currentEnabled(),
                isUserInput = source == NestedScrollSource.UserInput,
                onPullStarted = onCancelSnapBack,
            )
            return if (consumedY == 0f) Offset.Zero else Offset(0f, consumedY)
        }

        override suspend fun onPreFling(available: Velocity): Velocity {
            if (rawPullPx <= 0f) return Velocity.Zero
            val triggered = consumeRelease(currentEnabled())
            onRelease(triggered)
            return available
        }
    }
}

private fun pullDirectionSign(order: ActogramOrder): Float = when (order) {
    ActogramOrder.NEWEST_FIRST -> 1f
    ActogramOrder.OLDEST_FIRST -> -1f
}

internal fun captureTopRowAnchor(
    displayedRows: List<ActogramDisplayRow>,
    scrollOffsetPx: Float,
    rowHeightPx: Float,
): ActogramScrollAnchor? {
    if (displayedRows.isEmpty() || rowHeightPx <= 0f) return null
    val rawIndex = floor(scrollOffsetPx / rowHeightPx).toInt().coerceIn(0, displayedRows.lastIndex)
    val dataIndex = when (displayedRows[rawIndex]) {
        is ActogramDisplayRow.Data -> rawIndex
        is ActogramDisplayRow.Legend,
        is ActogramDisplayRow.Gap,
        -> {
            (rawIndex..displayedRows.lastIndex).firstOrNull { displayedRows[it] is ActogramDisplayRow.Data }
                ?: (rawIndex downTo 0).firstOrNull { displayedRows[it] is ActogramDisplayRow.Data }
                ?: return null
        }
    }
    val dataRow = displayedRows[dataIndex] as ActogramDisplayRow.Data
    return ActogramScrollAnchor(
        rowStartTime = dataRow.startTime,
        subRowOffsetPx = scrollOffsetPx - dataIndex * rowHeightPx,
    )
}

internal fun calculateAnchoredScrollOffset(
    displayedRows: List<ActogramDisplayRow>,
    order: ActogramOrder,
    anchor: ActogramScrollAnchor,
    rowHeightPx: Float,
    maxScrollOffsetPx: Float,
): Float {
    if (displayedRows.isEmpty() || rowHeightPx <= 0f) {
        return 0f
    }
    val exactIndex = displayedRows.indexOfFirst { row ->
        row is ActogramDisplayRow.Data && row.startTime == anchor.rowStartTime
    }
    if (exactIndex >= 0) {
        return (exactIndex * rowHeightPx + anchor.subRowOffsetPx).coerceIn(0f, maxScrollOffsetPx)
    }

    val dataRows = displayedRows.withIndex().filter { it.value is ActogramDisplayRow.Data }
    if (dataRows.isEmpty()) return 0f

    val newestTime = dataRows.maxOf { it.value.startTime }
    val oldestTime = dataRows.minOf { it.value.startTime }
    if (anchor.rowStartTime > newestTime) {
        return when (order) {
            ActogramOrder.NEWEST_FIRST -> 0f
            ActogramOrder.OLDEST_FIRST -> maxScrollOffsetPx
        }
    }
    if (anchor.rowStartTime < oldestTime) {
        return when (order) {
            ActogramOrder.NEWEST_FIRST -> maxScrollOffsetPx
            ActogramOrder.OLDEST_FIRST -> 0f
        }
    }

    val nearest = dataRows.minBy { indexedRow ->
        abs(Duration.between(indexedRow.value.startTime, anchor.rowStartTime).toMillis())
    }
    return (nearest.index * rowHeightPx + anchor.subRowOffsetPx).coerceIn(0f, maxScrollOffsetPx)
}

internal fun calculateVisibleForecastDays(
    displayedRows: List<ActogramDisplayRow>,
    rowHours: Double,
    forecastBaseDate: LocalDate?,
    scrollOffsetPx: Float,
    viewportHeightPx: Float,
    axisHeightPx: Float,
    rowHeightPx: Float,
    maxForecastDays: Int = MAX_FORECAST_DAYS,
): Int {
    if (
        forecastBaseDate == null ||
        displayedRows.isEmpty() ||
        rowHeightPx <= 0f ||
        viewportHeightPx <= axisHeightPx
    ) {
        return 0
    }

    val tauMode = isTauMode(rowHours)
    val contentHeightPx = viewportHeightPx - axisHeightPx
    val requireCenterVisible = contentHeightPx >= rowHeightPx
    var maxDaysAhead = 0

    for (index in displayedRows.indices) {
        val row = displayedRows[index] as? ActogramDisplayRow.Data ?: continue
        val rowTop = axisHeightPx + index * rowHeightPx - scrollOffsetPx
        val rowBottom = rowTop + rowHeightPx
        val isVisible = if (requireCenterVisible) {
            val rowCenter = rowTop + rowHeightPx * 0.5f
            rowCenter in axisHeightPx..viewportHeightPx
        } else {
            rowBottom > axisHeightPx && rowTop < viewportHeightPx
        }
        if (!isVisible) continue

        val rowDate = if (!tauMode) {
            row.date
        } else {
            row.row.overlays
                .asSequence()
                .filter { it.isForecast }
                .map { it.selection.date }
                .maxOrNull()
                ?: row.date
        }
        val daysAhead = ChronoUnit.DAYS.between(forecastBaseDate, rowDate).toInt()
        if (daysAhead > maxDaysAhead) {
            maxDaysAhead = daysAhead
        }
    }

    return maxDaysAhead.coerceIn(0, maxForecastDays)
}

@Composable
internal fun ActogramPullToForecastIndicator(
    progress: Float,
    isThresholdReached: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = DarkHourTheme.colors
    val accent = if (isThresholdReached) {
        colors.circadianForecast
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier.testTag("pull_to_forecast_indicator"),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 4.dp,
        border = BorderStroke(
            width = 1.dp,
            color = if (isThresholdReached) {
                colors.circadianForecast.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            },
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CircularProgressIndicator(
                progress = { progress.coerceIn(0f, 1f) },
                modifier = Modifier.size(16.dp),
                color = accent,
                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                strokeWidth = 2.dp,
                strokeCap = StrokeCap.Round,
            )
            Text(
                text = if (isThresholdReached) {
                    "Release for ${MAX_FORECAST_DAYS}d forecast"
                } else {
                    "Pull for ${MAX_FORECAST_DAYS}d forecast"
                },
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isThresholdReached) FontWeight.SemiBold else FontWeight.Medium,
                color = if (isThresholdReached) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

@Composable
internal fun ActogramForecastModeBar(
    visibleForecastDays: Int,
    onCancel: () -> Unit,
    onCommit: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = DarkHourTheme.colors
    val clampedDays = visibleForecastDays.coerceIn(0, MAX_FORECAST_DAYS)

    Surface(
        modifier = modifier.testTag("forecast_mode_bar"),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        shadowElevation = 6.dp,
        border = BorderStroke(
            width = 1.dp,
            color = colors.circadianForecast.copy(alpha = 0.45f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(colors.circadianForecast, CircleShape),
            )
            Text(
                text = "Forecast",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(end = 2.dp),
            )
            TextButton(
                onClick = onCancel,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = 1.dp, minHeight = 36.dp)
                    .testTag("forecast_mode_cancel"),
            ) {
                Text("Cancel")
            }
            Button(
                onClick = onCommit,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                ),
                modifier = Modifier
                    .defaultMinSize(minWidth = 1.dp, minHeight = 36.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("forecast_mode_commit"),
            ) {
                Text(
                    text = "Save ${clampedDays}d",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFeatureSettings = "tnum",
                    ),
                )
            }
        }
    }
}
