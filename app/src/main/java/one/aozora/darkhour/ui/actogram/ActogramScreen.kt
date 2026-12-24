package one.aozora.darkhour.ui.actogram

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import one.aozora.darkhour.BuildConfig
import one.aozora.darkhour.data.HealthConnectAccess
import one.aozora.darkhour.data.HistoryPermissionState
import one.aozora.darkhour.ui.LocalActogramDisplay
import one.aozora.darkhour.ui.LocalAppSettings
import one.aozora.darkhour.ui.LocalDeveloperCircadian
import one.aozora.darkhour.ui.LocalHealthConnectState
import one.aozora.darkhour.ui.LocalScheduleState
import one.aozora.darkhour.ui.theme.DarkHourIcons
import one.aozora.darkhour.ui.theme.DarkHourTheme

@Composable
fun ActogramScreen(
    onTransformingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val actogramDisplay = LocalActogramDisplay.current
    val layout = actogramDisplay.layout
    val options = actogramDisplay.options
    val onOptionsChange = actogramDisplay.onOptionsChange
    val isForecastMode = actogramDisplay.isForecastMode
    val (settings, onSettingsChange) = LocalAppSettings.current
    val schedule = LocalScheduleState.current
    val healthConnect = LocalHealthConnectState.current
    val developerCircadian = LocalDeveloperCircadian.current

    if (healthConnect.access != HealthConnectAccess.CONNECTED) {
        HealthConnectGate(
            access = healthConnect.access,
            onRequestPermissions = healthConnect.onRequestHealthPermissions,
            onInstallHealthConnect = healthConnect.onInstallHealthConnect,
            onOpenHealthConnect = healthConnect.onOpenHealthConnect,
            modifier = modifier,
        )
        return
    }

    val useIsoDateTime = settings.useIsoDateTime
    var showOptions by remember { mutableStateOf(false) }
    var showDeveloperTools by remember { mutableStateOf(false) }
    var selection by remember(layout) { mutableStateOf<ActogramSelection?>(null) }
    var visibleForecastDays by remember(settings.forecastDays, isForecastMode) {
        mutableIntStateOf(settings.forecastDays)
    }

    val backDispatcherOwner = LocalNavigationEventDispatcherOwner.current
    val forecastBackState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    if (backDispatcherOwner != null) {
        NavigationBackHandler(
            state = forecastBackState,
            isBackEnabled = isForecastMode,
            onBackCompleted = actogramDisplay.onCancelForecastMode,
        )
    }
    val backProgress = (forecastBackState.transitionState as? NavigationEventTransitionState.InProgress)
        ?.latestEvent
        ?.progress
        ?: 0f

    val colors = DarkHourTheme.colors
    Column(modifier = modifier.fillMaxSize().background(colors.actogramBackground)) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            ActogramCanvas(
                layout = layout,
                options = options,
                useIsoDateTime = useIsoDateTime,
                selection = selection,
                onSelectionChange = { selection = it },
                onRowHeightChange = { onOptionsChange(options.copy(rowHeightDp = it)) },
                onTransformingChange = onTransformingChange,
                reservedLeftAxisWidth = 40.dp,
                dayHighlights = settings.dayHighlights,
                isForecastMode = isForecastMode,
                canEnterForecastMode = actogramDisplay.canEnterForecastMode,
                forecastBaseDate = actogramDisplay.forecastBaseDate,
                layoutForecastDays = actogramDisplay.layoutForecastDays,
                savedForecastDays = settings.forecastDays,
                onEnterForecastMode = actogramDisplay.onEnterForecastMode,
                onVisibleForecastDaysChange = { visibleForecastDays = it },
                modifier = Modifier.fillMaxSize().testTag("actogram_canvas"),
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .height(ActogramMetricsDefaults.AxisHeightDp.dp)
                    .padding(start = 4.dp, top = 2.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 34.dp, height = 24.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .clickable(role = Role.Button, onClick = { showOptions = true })
                        .testTag("actogram_options"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = DarkHourIcons.Tune,
                        contentDescription = "Visualization options",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            if (BuildConfig.DEBUG && !isForecastMode) {
                SmallFloatingActionButton(
                    onClick = { showDeveloperTools = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .testTag("circadian_developer_tools"),
                    containerColor = colors.developerFabContainer,
                    contentColor = colors.developerFabContent,
                ) {
                    Icon(Icons.Outlined.Build, contentDescription = "Circadian developer tools")
                }
            }
            if (
                !isForecastMode &&
                healthConnect.dataRange.extendsBeyondDefaultPeriod &&
                healthConnect.historyPermissionState == HistoryPermissionState.AVAILABLE_NOT_GRANTED &&
                !settings.historyAccessCalloutDismissed
            ) {
                HistoryAccessCallout(
                    dataRange = healthConnect.dataRange,
                    onAllowHistory = healthConnect.onRequestHistoryPermission,
                    onDismiss = {
                        onSettingsChange(
                            settings.copy(historyAccessCalloutDismissed = true),
                        )
                    },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 36.dp)
                        .testTag("actogram_history_callout"),
                )
            }
            val forecastBarAtTop = options.order == ActogramOrder.OLDEST_FIRST
            androidx.compose.animation.AnimatedVisibility(
                visible = isForecastMode,
                enter = slideInVertically(initialOffsetY = { if (forecastBarAtTop) -it else it }) +
                    fadeIn(),
                exit = slideOutVertically(targetOffsetY = { if (forecastBarAtTop) -it else it }) +
                    fadeOut(),
                modifier = Modifier
                    .align(if (forecastBarAtTop) Alignment.TopCenter else Alignment.BottomCenter)
                    .padding(
                        start = 16.dp,
                        end = 16.dp,
                        top = if (forecastBarAtTop) (ActogramMetricsDefaults.AxisHeightDp + 8).dp else 0.dp,
                        bottom = if (forecastBarAtTop) 0.dp else 12.dp,
                    )
                    .graphicsLayer {
                        val scale = 1f - (backProgress * 0.06f)
                        scaleX = scale
                        scaleY = scale
                        alpha = (1f - backProgress * 0.35f).coerceIn(0f, 1f)
                    },
            ) {
                ActogramForecastModeBar(
                    visibleForecastDays = visibleForecastDays,
                    onCancel = actogramDisplay.onCancelForecastMode,
                    onCommit = { actogramDisplay.onCommitForecastMode(visibleForecastDays) },
                )
            }
        }
        AnimatedVisibility(
            visible = selection != null,
            enter = slideInVertically(initialOffsetY = { it }) +
                expandVertically(expandFrom = Alignment.Bottom) +
                fadeIn(),
            exit = slideOutVertically(targetOffsetY = { it }) +
                shrinkVertically(shrinkTowards = Alignment.Bottom) +
                fadeOut(),
        ) {
            selection?.let {
                ActogramDetailsPanel(
                    selection = it,
                    sleepMetadata = (it as? ActogramSelection.Sleep)?.let { sleep ->
                        actogramDisplay.recordMetadata[sleep.logId]
                    },
                    useIsoDateTime = useIsoDateTime,
                    onEditScheduleEntry = if (isForecastMode) {
                        null
                    } else {
                        { entryId ->
                            selection = null
                            schedule.onEditEntry(entryId)
                        }
                    },
                    onDismiss = { selection = null },
                )
            }
        }
    }

    if (showOptions) {
        ActogramOptionsSheet(
            options = options,
            onOptionsChange = onOptionsChange,
            onDismiss = { showOptions = false },
        )
    }
    if (BuildConfig.DEBUG && showDeveloperTools) {
        CircadianDeveloperSheet(
            state = developerCircadian,
            onDismiss = { showDeveloperTools = false },
        )
    }
}
