package com.xiaoyumi.droidbuild.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * An icon button that explains itself: long-press (or hover, on devices that support it) shows a
 * small tooltip with [tooltip].
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TooltipIconButton(
    tooltip: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    var show by remember { mutableStateOf(false) }
    // Kept composed while the fade-out animation runs, so the tooltip is not cut off abruptly.
    var mounted by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    Box {
        Box(
            modifier = modifier
                .defaultMinSize(40.dp, 40.dp)
                .clip(CircleShape)
                .then(
                    if (enabled) Modifier.combinedClickable(
                        onClick = onClick,
                        onLongClick = {
                            mounted = true
                            show = true
                            scope.launch {
                                delay(2400)
                                show = false
                            }
                        },
                    ) else Modifier
                ),
            contentAlignment = Alignment.Center,
        ) {
            CompositionLocalProvider(
                LocalContentColor provides if (enabled) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
            ) { content() }
        }
        LaunchedEffect(show, mounted) {
            if (!show && mounted) {
                delay(200)
                if (!show) mounted = false
            }
        }
        if (mounted) {
            Popup(
                offset = IntOffset(
                    x = with(density) { (-40).dp.roundToPx() },
                    y = with(density) { 44.dp.roundToPx() },
                ),
                onDismissRequest = { show = false },
            ) {
                AnimatedVisibility(
                    visible = show,
                    enter = fadeIn(tween(140)),
                    exit = fadeOut(tween(140)),
                ) {
                Surface(
                    shadowElevation = 4.dp,
                    shape = MaterialTheme.shapes.small,
                    color = MaterialTheme.colorScheme.inverseSurface,
                ) {
                    Text(
                        tooltip,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                    )
                }
                }
            }
        }
    }
}
