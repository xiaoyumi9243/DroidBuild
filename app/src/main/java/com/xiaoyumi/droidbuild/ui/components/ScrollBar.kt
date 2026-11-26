package com.xiaoyumi.droidbuild.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/**
 * Android only shows a scrollbar while the finger is dragging, so these modifiers draw one on the
 * right edge. It fades in while scrolling, fades out when idle, follows the real scroll progress and
 * can be dragged with a finger or a mouse.
 *
 * The bar lives in a gutter that is *reserved* on the right: the content is measured with a
 * reduced width, so the bar never overlaps text or list rows.
 *
 * IMPORTANT: put the modifier BEFORE the scrolling one, e.g.
 *   Modifier.fillMaxSize().verticalScrollBar(state).verticalScroll(state)
 */
@Composable
private fun scrollbarAlpha(active: Boolean): Float {
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(active) {
        if (active) shown = true
        else {
            delay(1200)
            shown = false
        }
    }
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(280), label = "scrollbar")
    return alpha
}

private val barWidth = 4.dp

/** Width reserved at the right of the content for the bar plus breathing room. */
private val gutterWidth = 8.dp

/** Narrows the measured content by the gutter width; the bar is drawn inside the freed strip. */
private fun Modifier.scrollbarGutter(gutterDp: androidx.compose.ui.unit.Dp): Modifier =
    this.padding(end = gutterDp)

@Composable
fun Modifier.verticalScrollBar(scroll: ScrollState): Modifier {
    val alpha = scrollbarAlpha(scroll.isScrollInProgress)
    val barColor = Color.Gray.copy(alpha = 0.55f * alpha)
    // Read in composition so layout/scroll changes recompose (and therefore redraw).
    val maxScroll = scroll.maxValue
    val viewport = scroll.viewportSize
    val scrolled = scroll.value
    val gutterPx = with(LocalDensity.current) { gutterWidth.roundToPx() }

    val drag = Modifier.pointerInput(scroll, gutterPx) {
        var dragging = false
        detectDragGestures(
            onDragStart = { offset -> dragging = offset.x >= size.width - gutterPx },
            onDragEnd = { dragging = false },
            onDragCancel = { dragging = false },
            onDrag = { change, amount ->
                if (dragging) {
                    change.consume()
                    val max = scroll.maxValue
                    if (max > 0) {
                        val vp = if (scroll.viewportSize > 0) scroll.viewportSize else size.height
                        val minH = 40.dp.toPx().coerceAtMost(vp.toFloat())
                        val thumbH = (vp * (vp.toFloat() / (vp + max.toFloat())))
                            .coerceIn(minH, vp.toFloat())
                        val travel = (vp - thumbH).coerceAtLeast(1f)
                        scroll.dispatchRawDelta(amount.y * (max.toFloat() / travel))
                    }
                }
            },
        )
    }

    return this
        .scrollbarGutter(gutterWidth)
        .then(drag)
        .drawWithContent {
            drawContent()
            if (alpha <= 0.01f || maxScroll <= 0) return@drawWithContent
            val vp = if (viewport > 0) viewport.toFloat() else size.height
            val max = maxScroll.toFloat()
            val minH = 40.dp.toPx().coerceAtMost(vp)
            val thumbH = (vp * (vp / (vp + max))).coerceIn(minH, vp)
            val travel = (vp - thumbH).coerceAtLeast(0f)
            val y = ((scrolled.toFloat() / max) * travel).coerceIn(0f, travel)
            val w = barWidth.toPx()
            drawRoundRect(
                color = barColor,
                topLeft = Offset(size.width - w - 2.dp.toPx(), y),
                size = Size(w, thumbH),
                cornerRadius = CornerRadius(w / 2),
            )
        }
}

@Composable
fun Modifier.lazyScrollBar(state: LazyListState): Modifier {
    val alpha = scrollbarAlpha(state.isScrollInProgress)
    val barColor = Color.Gray.copy(alpha = 0.55f * alpha)
    val layoutInfo = state.layoutInfo
    val visible = layoutInfo.visibleItemsInfo.size
    val total = layoutInfo.totalItemsCount
    val firstIndex = state.firstVisibleItemIndex
    val firstOffset = state.firstVisibleItemScrollOffset
    val gutterPx = with(LocalDensity.current) { gutterWidth.roundToPx() }

    val drag = Modifier.pointerInput(state, gutterPx) {
        var dragging = false
        detectDragGestures(
            onDragStart = { offset -> dragging = offset.x >= size.width - gutterPx },
            onDragEnd = { dragging = false },
            onDragCancel = { dragging = false },
            onDrag = { change, amount ->
                if (dragging) {
                    change.consume()
                    state.dispatchRawDelta(amount.y)
                }
            },
        )
    }

    return this
        .scrollbarGutter(gutterWidth)
        .then(drag)
        .drawWithContent {
            drawContent()
            if (alpha <= 0.01f || total <= 0 || visible <= 0) return@drawWithContent
            val fraction = (visible.toFloat() / total).coerceIn(0f, 1f)
            val minH = 40.dp.toPx().coerceAtMost(size.height)
            val thumbH = (size.height * fraction).coerceIn(minH, size.height)
            val travel = (size.height - thumbH).coerceAtLeast(0f)
            val itemSize = size.height / visible.toFloat()
            val progress = ((firstIndex.toFloat() * itemSize + firstOffset) /
                (total.toFloat() * itemSize)).coerceIn(0f, 1f)
            val w = barWidth.toPx()
            drawRoundRect(
                color = barColor,
                topLeft = Offset(size.width - w - 2.dp.toPx(), progress * travel),
                size = Size(w, thumbH),
                cornerRadius = CornerRadius(w / 2),
            )
        }
}
