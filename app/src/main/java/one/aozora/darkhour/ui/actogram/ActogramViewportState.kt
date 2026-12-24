package one.aozora.darkhour.ui.actogram

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlin.math.abs

/**
 * Owns scroll position and in-flight pinch-zoom state for [ActogramCanvas] so gesture updates,
 * external row-height changes, and bounds clamping share one synchronized source of truth.
 */
@Stable
internal class ActogramViewportState(
    initialScrollOffsetPx: Float = 0f,
    initialUserScrolled: Boolean = false,
) {
    var scrollOffsetPx by mutableFloatStateOf(initialScrollOffsetPx)
        private set
    var userScrolledFromInitialPosition by mutableStateOf(initialUserScrolled)
        private set
    var activeGestureRowHeightDp by mutableStateOf<Float?>(null)
        private set
    var isTransforming by mutableStateOf(false)
        private set

    private var lastObservedExternalRowHeightDp: Float? = null

    fun displayedRowHeightDp(externalRowHeightDp: Float): Float =
        activeGestureRowHeightDp ?: externalRowHeightDp

    fun syncExternalRowHeight(externalRowHeightDp: Float) {
        val previous = lastObservedExternalRowHeightDp
        lastObservedExternalRowHeightDp = externalRowHeightDp
        val active = activeGestureRowHeightDp ?: return
        val changedExternally = previous != null && abs(previous - externalRowHeightDp) >= 0.001f
        val settled = abs(active - externalRowHeightDp) < 0.001f
        if (!isTransforming && (changedExternally || settled)) {
            activeGestureRowHeightDp = null
        }
    }

    fun resetInitialScrollTracking() {
        userScrolledFromInitialPosition = false
    }

    fun applyScrollDelta(deltaPx: Float, maxScrollOffsetPx: Float): Float {
        val oldOffset = scrollOffsetPx
        if (abs(deltaPx) > 0.001f) {
            userScrolledFromInitialPosition = true
        }
        scrollOffsetPx = (scrollOffsetPx - deltaPx).coerceIn(0f, maxScrollOffsetPx)
        return oldOffset - scrollOffsetPx
    }

    fun snapScrollOffset(
        offsetPx: Float,
        maxScrollOffsetPx: Float,
        markUserScrolled: Boolean = true,
    ) {
        if (markUserScrolled) {
            userScrolledFromInitialPosition = true
        }
        scrollOffsetPx = offsetPx.coerceIn(0f, maxScrollOffsetPx)
    }

    fun beginTransform() {
        isTransforming = true
    }

    fun applyTransformFrame(frame: ActogramGestureFrame) {
        userScrolledFromInitialPosition = true
        scrollOffsetPx = frame.scrollOffsetPx.coerceIn(0f, frame.maxScrollOffsetPx)
        if (frame.updatesRowHeight) {
            activeGestureRowHeightDp = frame.rowHeightDp
        }
    }

    fun endTransform(maxScrollOffsetPx: Float) {
        isTransforming = false
        scrollOffsetPx = scrollOffsetPx.coerceIn(0f, maxScrollOffsetPx)
    }

    fun reconcileBounds(maxScrollOffsetPx: Float, order: ActogramOrder) {
        if (isTransforming) return
        if (!userScrolledFromInitialPosition) {
            scrollOffsetPx = when (order) {
                ActogramOrder.OLDEST_FIRST -> maxScrollOffsetPx
                ActogramOrder.NEWEST_FIRST -> 0f
            }
        } else if (scrollOffsetPx > maxScrollOffsetPx) {
            scrollOffsetPx = maxScrollOffsetPx
        }
    }

    companion object {
        val Saver = listSaver<ActogramViewportState, Any>(
            save = { listOf(it.scrollOffsetPx, it.userScrolledFromInitialPosition) },
            restore = { saved ->
                ActogramViewportState(
                    initialScrollOffsetPx = saved[0] as Float,
                    initialUserScrolled = saved[1] as Boolean,
                )
            },
        )
    }
}

@Composable
internal fun rememberActogramViewportState(order: ActogramOrder): ActogramViewportState {
    val state = rememberSaveable(saver = ActogramViewportState.Saver) {
        ActogramViewportState()
    }
    var lastOrder by rememberSaveable { mutableStateOf(order) }
    LaunchedEffect(order) {
        if (order != lastOrder) {
            lastOrder = order
            state.resetInitialScrollTracking()
        }
    }
    return state
}
