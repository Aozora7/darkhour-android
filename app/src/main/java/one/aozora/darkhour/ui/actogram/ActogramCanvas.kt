package one.aozora.darkhour.ui.actogram

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberScrollableState
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import one.aozora.darkhour.ui.settings.DayOfWeekHighlightSettings
import one.aozora.darkhour.ui.theme.DarkHourTheme
import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.max

@Composable
fun ActogramCanvas(
    modifier: Modifier = Modifier,
    layout: ActogramLayout,
    options: ActogramDisplayOptions,
    useIsoDateTime: Boolean,
    selection: ActogramSelection?,
    onSelectionChange: (ActogramSelection?) -> Unit,
    onRowHeightChange: (Float) -> Unit,
    onTransformingChange: (Boolean) -> Unit,
    onGestureFrame: ((ActogramGestureFrame) -> Unit)? = null,
    bottomClearance: Dp = 0.dp,
    reservedLeftAxisWidth: Dp = 0.dp,
    currentTime: Instant? = null,
    currentZone: ZoneId? = null,
    dayHighlights: DayOfWeekHighlightSettings = DayOfWeekHighlightSettings(),
) {
    val density = LocalDensity.current
    val chartColors = DarkHourTheme.colors
    val drawPaints = remember { ActogramDrawPaints() }
    val currentTimeSnapshot = rememberActogramCurrentTime(currentTime, currentZone)
    val use24HourTime =
        useIsoDateTime || android.text.format.DateFormat.is24HourFormat(LocalContext.current)
    val viewportState = rememberActogramViewportState(options.order)
    SideEffect {
        viewportState.syncExternalRowHeight(options.rowHeightDp)
    }

    val displayedRowHeightDp = viewportState.displayedRowHeightDp(options.rowHeightDp)
    val accessibilitySummary = remember(layout.hasRealData, layout.rows.size, layout.hiddenChronologicalTailRows) {
        actogramContentDescription(layout)
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                contentDescription = accessibilitySummary
                stateDescription = "Row height ${"%.1f".format(displayedRowHeightDp)}"
            },
    ) {
        val viewportHeightPx = with(density) { maxHeight.toPx() }
        val axisHeightPx = with(density) { ActogramMetricsDefaults.AxisHeightDp.dp.toPx() }
        val minimumHeightPx = with(density) { ActogramMetricsDefaults.MinimumContentHeightDp.dp.toPx() }
        val bottomClearancePx = with(density) { bottomClearance.toPx() }
        val reservedLeftAxisPx = with(density) { reservedLeftAxisWidth.toPx() }
        val rowHeightPx = with(density) { displayedRowHeightDp.dp.toPx() }

        val visibleRealRowCount =
            (layout.rows.size - layout.hiddenChronologicalTailRows).coerceAtLeast(0)
        val legendRowCount = if (layout.hasRealData && layout.rows.isNotEmpty()) 2 else 0
        val baseRowCount = visibleRealRowCount + legendRowCount
        val rowsNeededForViewport = ceil(
            ((viewportHeightPx - axisHeightPx).coerceAtLeast(0f) / rowHeightPx).toDouble(),
        ).toInt()
        val displayRowCount = max(baseRowCount, rowsNeededForViewport)
        val displayedRows = remember(layout, options.order, displayRowCount) {
            layout.rowsForDisplay(
                order = options.order,
                minimumRows = displayRowCount,
                includeLegend = true,
            )
        }

        val tauMode = isTauMode(layout.rowHours)
        val displayedLabels = remember(
            displayedRows,
            tauMode,
            use24HourTime,
            useIsoDateTime,
            options.showDateLabels,
        ) {
            if (!options.showDateLabels) {
                emptyList()
            } else {
                displayedRows.map { row ->
                    row.label(
                        rowHours = layout.rowHours,
                        zoneOffset = layout.zoneOffset,
                        use24HourTime = use24HourTime,
                        useIsoDateTime = useIsoDateTime,
                    )
                }
            }
        }
        val labelTextSizePx = actogramLabelTextSizePx(rowHeightPx, density.density, tauMode)
        val labelWidthPx = remember(
            displayedLabels,
            labelTextSizePx,
            density.density,
            tauMode,
            useIsoDateTime,
            options.showDateLabels,
        ) {
            calculateActogramLabelWidthPx(
                labels = displayedLabels,
                rowHeightPx = rowHeightPx,
                density = density.density,
                showDateLabels = options.showDateLabels,
                tauMode = tauMode,
                useIsoDateTime = useIsoDateTime,
            )
        }

        val maxScrollOffsetPx = calculateActogramMaxScrollOffset(
            realRowCount = baseRowCount,
            rowHeightPx = rowHeightPx,
            viewportHeightPx = viewportHeightPx,
            axisHeightPx = axisHeightPx,
            minimumHeightPx = minimumHeightPx,
            bottomPaddingPx = bottomClearancePx,
        )

        val currentMaxScrollOffsetPx by rememberUpdatedState(maxScrollOffsetPx)
        val currentBaseRowCount by rememberUpdatedState(baseRowCount)
        val currentViewportHeightPx by rememberUpdatedState(viewportHeightPx)
        val currentRowHeightDp by rememberUpdatedState(displayedRowHeightDp)
        val currentRowHeightChange by rememberUpdatedState(onRowHeightChange)
        val currentTransformingChange by rememberUpdatedState(onTransformingChange)
        val currentGestureFrame by rememberUpdatedState(onGestureFrame)
        val currentDisplayedRows by rememberUpdatedState(displayedRows)
        val currentOptions by rememberUpdatedState(options)
        val currentRowHours by rememberUpdatedState(layout.rowHours)
        val currentLabelWidthPx by rememberUpdatedState(labelWidthPx)
        val currentSelectionChange by rememberUpdatedState(onSelectionChange)

        val scrollableState = rememberScrollableState { delta ->
            viewportState.applyScrollDelta(delta, currentMaxScrollOffsetPx)
        }

        LaunchedEffect(
            maxScrollOffsetPx,
            viewportState.isTransforming,
            options.order,
            viewportState.userScrolledFromInitialPosition,
        ) {
            viewportState.reconcileBounds(maxScrollOffsetPx, options.order)
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(density.density, axisHeightPx, minimumHeightPx, bottomClearancePx) {
                    detectActogramTransformGestures(
                        viewportState = viewportState,
                        density = density.density,
                        axisHeightPx = axisHeightPx,
                        minimumHeightPx = minimumHeightPx,
                        bottomPaddingPx = bottomClearancePx,
                        currentViewportHeightPx = { currentViewportHeightPx },
                        currentBaseRowCount = { currentBaseRowCount },
                        currentRowHeightDp = { currentRowHeightDp },
                        currentMaxScrollOffsetPx = { currentMaxScrollOffsetPx },
                        onRowHeightChange = { currentRowHeightChange(it) },
                        onTransformingChange = { currentTransformingChange(it) },
                        onGestureFrame = { currentGestureFrame?.invoke(it) },
                    )
                }
                .scrollable(
                    state = scrollableState,
                    orientation = Orientation.Vertical,
                ),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(density.density) {
                        detectTapGestures { position ->
                            currentSelectionChange(
                                hitTestActogram(
                                    rows = currentDisplayedRows,
                                    options = currentOptions,
                                    rowHours = currentRowHours,
                                    canvasWidth = size.width.toFloat(),
                                    position = position,
                                    density = density.density,
                                    labelWidthPx = currentLabelWidthPx,
                                    verticalScrollOffsetPx = viewportState.scrollOffsetPx,
                                    rowHeightDp = currentRowHeightDp,
                                ),
                            )
                        }
                    },
            ) {
                val visibleRows = calculateVisibleRowWindow(
                    rowCount = displayedRows.size,
                    scrollOffsetPx = viewportState.scrollOffsetPx,
                    viewportHeightPx = viewportHeightPx,
                    axisHeightPx = axisHeightPx,
                    rowHeightPx = rowHeightPx,
                )
                drawActogram(
                    layout = layout,
                    displayedRows = displayedRows,
                    displayedLabels = displayedLabels,
                    visibleRows = visibleRows,
                    verticalScrollOffset = viewportState.scrollOffsetPx,
                    rowHeightDp = displayedRowHeightDp,
                    options = options,
                    selection = selection,
                    use24HourTime = use24HourTime,
                    useIsoDateTime = useIsoDateTime,
                    labelWidth = labelWidthPx,
                    reservedLeftAxisPx = reservedLeftAxisPx,
                    colors = chartColors,
                    paints = drawPaints,
                    currentTime = currentTimeSnapshot.first,
                    currentZone = currentTimeSnapshot.second,
                    dayHighlights = dayHighlights,
                )
            }
        }
    }
}

@Composable
private fun rememberActogramCurrentTime(
    fixedCurrentTime: Instant?,
    fixedCurrentZone: ZoneId?,
): Pair<Instant, ZoneId> {
    if (fixedCurrentTime != null) {
        return fixedCurrentTime to (fixedCurrentZone ?: ZoneId.systemDefault())
    }
    var snapshot by remember(fixedCurrentZone) {
        mutableStateOf(Instant.now() to (fixedCurrentZone ?: ZoneId.systemDefault()))
    }
    if (!LocalInspectionMode.current) {
        val context = LocalContext.current
        DisposableEffect(context, fixedCurrentZone) {
            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context?, intent: Intent?) {
                    snapshot = Instant.now() to (fixedCurrentZone ?: ZoneId.systemDefault())
                }
            }
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_TIME_TICK)
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            }
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            onDispose {
                context.unregisterReceiver(receiver)
            }
        }
        val lifecycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifecycleOwner, fixedCurrentZone) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    snapshot = Instant.now() to (fixedCurrentZone ?: ZoneId.systemDefault())
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }
    }
    return snapshot
}

internal fun actogramContentDescription(layout: ActogramLayout): String {
    if (!layout.hasRealData) return "Sleep actogram, no sleep records"
    val visibleDays = (layout.rows.size - layout.hiddenChronologicalTailRows).coerceAtLeast(0)
    return "Sleep actogram showing $visibleDays ${if (visibleDays == 1) "day" else "days"}"
}

private suspend fun PointerInputScope.detectActogramTransformGestures(
    viewportState: ActogramViewportState,
    density: Float,
    axisHeightPx: Float,
    minimumHeightPx: Float,
    bottomPaddingPx: Float,
    currentViewportHeightPx: () -> Float,
    currentBaseRowCount: () -> Int,
    currentRowHeightDp: () -> Float,
    currentMaxScrollOffsetPx: () -> Float,
    onRowHeightChange: (Float) -> Unit,
    onTransformingChange: (Boolean) -> Unit,
    onGestureFrame: (ActogramGestureFrame) -> Unit,
) {
    awaitEachGesture {
        var gestureTransforming = false
        var tracker: ActogramGestureTracker? = null
        var pendingRowHeightDp: Float? = null

        try {
            do {
                val event = awaitPointerEvent()
                val pressed = event.changes.count { it.pressed }

                if (pressed >= 2) {
                    val activeTracker = tracker ?: ActogramGestureTracker(
                        initialScrollPx = viewportState.scrollOffsetPx,
                        initialRowHeightDp = currentRowHeightDp(),
                        density = density,
                        axisHeightPx = axisHeightPx,
                        viewportHeightPx = currentViewportHeightPx(),
                        minimumHeightPx = minimumHeightPx,
                        realRowCount = currentBaseRowCount(),
                        bottomPaddingPx = bottomPaddingPx,
                    ).also { tracker = it }

                    if (!gestureTransforming) {
                        gestureTransforming = true
                        viewportState.beginTransform()
                        onTransformingChange(true)
                        activeTracker.sync(viewportState.scrollOffsetPx, currentRowHeightDp())
                    }

                    val zoom = event.calculateZoom()
                    val pan = event.calculatePan()
                    val update = activeTracker.onTransformFrame(
                        pointerCount = pressed,
                        focalY = event.calculateCentroid().y,
                        zoomDelta = zoom,
                        panY = pan.y,
                    )
                    val frame = update.frame

                    if (frame.reanchored || zoom != 1f || pan.y != 0f) {
                        onGestureFrame(frame)
                    }
                    if (update.updatesScroll && (zoom != 1f || pan.y != 0f)) {
                        viewportState.applyTransformFrame(frame)
                        if (frame.updatesRowHeight) {
                            pendingRowHeightDp = frame.rowHeightDp
                        }
                    }
                    event.changes.forEach { it.consume() }
                } else if (gestureTransforming) {
                    tracker?.releasePointers()
                    event.changes.forEach { it.consume() }
                }
            } while (event.changes.any { it.pressed })
        } finally {
            if (gestureTransforming) {
                pendingRowHeightDp?.let(onRowHeightChange)
                onTransformingChange(false)
                viewportState.endTransform(currentMaxScrollOffsetPx())
            }
        }
    }
}
