package com.example.english.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.*
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/** Keep the thumb visible while there is content below or above the viewport. */
@Composable
fun CustomScrollbar(scrollState: ScrollState, modifier: Modifier = Modifier) {
    val range = scrollState.maxValue
    if (range <= 0 || range == Int.MAX_VALUE) return
    val viewport = scrollState.viewportSize.toFloat()
    val minThumb = with(LocalDensity.current) { 36.dp.toPx() }
    var height by remember { mutableIntStateOf(0) }
    val thumb = (height * viewport / (viewport + range)).coerceIn(minOf(height * .7f, minThumb), height.toFloat())
    val travel = height - thumb
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Canvas(modifier.fillMaxHeight().width(20.dp).padding(vertical = 6.dp)
        .onSizeChanged { height = it.height }
        .draggable(rememberDraggableState { delta ->
            if (travel > 0) scrollState.dispatchRawDelta(delta * range / travel)
        }, orientation = Orientation.Vertical)) {
        val width = 4.dp.toPx()
        val x = (size.width - width) / 2
        val radius = CornerRadius(width / 2)
        drawRoundRect(color.copy(alpha = .16f), Offset(x, 0f), Size(width, size.height), radius)
        drawRoundRect(color.copy(alpha = .82f), Offset(x, travel * scrollState.value / range), Size(width, thumb), radius)
    }
}
