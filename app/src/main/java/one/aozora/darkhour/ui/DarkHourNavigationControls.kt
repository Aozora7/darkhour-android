package one.aozora.darkhour.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
internal fun AppNavigationBar(
    selectedIndex: Int,
    pagerState: PagerState,
    onSelected: (Int) -> Unit,
    enabled: Boolean = true,
) {
    val selectedAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.65f,
        label = "navSelectedAlpha",
    )
    val unselectedAlpha by animateFloatAsState(
        targetValue = if (enabled) 0.7f else 0.22f,
        label = "navUnselectedAlpha",
    )
    val indicatorAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.35f,
        label = "navIndicatorAlpha",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
            .selectableGroup()
            .testTag("bottom_navigation"),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val density = LocalDensity.current
            val itemWidth = maxWidth / DestinationItems.size
            val itemWidthPx = with(density) { itemWidth.toPx() }
            val textMeasurer = rememberTextMeasurer()
            val labelStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
            val horizontalContentWidth = with(density) { (20.dp + 8.dp).toPx() }
            val useStackedItems = remember(itemWidthPx, labelStyle, horizontalContentWidth) {
                DestinationItems.any { item ->
                    val labelWidth = textMeasurer.measure(
                        text = item.destination.label,
                        style = labelStyle,
                        maxLines = 1,
                    ).size.width
                    labelWidth + horizontalContentWidth > itemWidthPx
                }
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .height(if (useStackedItems) 64.dp else 48.dp),
            ) {
                DestinationItems.forEachIndexed { index, item ->
                    val selected = selectedIndex == index
                    val itemAlpha = if (selected) selectedAlpha else unselectedAlpha
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(
                                selected = selected,
                                enabled = enabled,
                                onClick = { onSelected(index) },
                                role = Role.Tab,
                            )
                            .testTag("destination_${item.destination.name.lowercase()}"),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (useStackedItems) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 4.dp)
                                    .alpha(itemAlpha),
                            ) {
                                AppNavigationIcon(item = item, selected = selected)
                                Spacer(Modifier.height(2.dp))
                                AppNavigationLabel(item = item, selected = selected)
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.alpha(itemAlpha),
                            ) {
                                AppNavigationIcon(item = item, selected = selected)
                                Spacer(Modifier.width(8.dp))
                                AppNavigationLabel(item = item, selected = selected)
                            }
                        }
                    }
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .offset {
                        val pagerPosition =
                            pagerState.currentPage + pagerState.currentPageOffsetFraction
                        IntOffset(
                            x = (itemWidthPx * pagerPosition.coerceIn(
                                0f,
                                DestinationItems.lastIndex.toFloat(),
                            )).roundToInt(),
                            y = 0,
                        )
                    }
                    .width(itemWidth)
                    .height(3.dp)
                    .alpha(indicatorAlpha)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
    }
}

@Composable
private fun AppNavigationIcon(
    item: DestinationItem,
    selected: Boolean,
) {
    Icon(
        imageVector = item.icon,
        contentDescription = null,
        modifier = Modifier.size(20.dp),
        tint = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
}

@Composable
private fun AppNavigationLabel(
    item: DestinationItem,
    selected: Boolean,
) {
    Text(
        text = item.destination.label,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = if (selected) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        softWrap = false,
    )
}

@Composable
internal fun AppNavigationRail(
    selectedIndex: Int,
    onSelected: (Int) -> Unit,
    enabled: Boolean = true,
) {
    val selectedAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.65f,
        label = "railSelectedAlpha",
    )
    val unselectedAlpha by animateFloatAsState(
        targetValue = if (enabled) 1f else 0.24f,
        label = "railUnselectedAlpha",
    )

    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("navigation_rail"),
    ) {
        DestinationItems.forEachIndexed { index, item ->
            val selected = selectedIndex == index
            NavigationRailItem(
                selected = selected,
                enabled = enabled,
                onClick = { onSelected(index) },
                icon = { Icon(item.icon, contentDescription = null) },
                label = { Text(item.destination.label) },
                modifier = Modifier
                    .alpha(if (selected) selectedAlpha else unselectedAlpha)
                    .testTag("destination_${item.destination.name.lowercase()}"),
            )
        }
    }
}
