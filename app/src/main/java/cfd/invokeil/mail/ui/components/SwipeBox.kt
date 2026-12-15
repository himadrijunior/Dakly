package cfd.invokeil.mail.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import cfd.invokeil.mail.core.datastore.SwipeAction
import cfd.invokeil.mail.ui.theme.LocalDaklyExtraColors
import cfd.invokeil.mail.ui.theme.LocalDaklyShapes
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Custom swipe box (§4.1): 1:1 finger-follow reveal, short + long thresholds,
 * per-action colors + icon + label, haptic at threshold. Short/long actions
 * configurable per direction (DESIGN_SYSTEM §7).
 */
@Composable
fun SwipeBox(
    shortAction: SwipeAction,
    longAction: SwipeAction,
    onAction: (SwipeAction) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    clipShape: androidx.compose.ui.graphics.Shape = LocalDaklyShapes.current.card,
    content: @Composable () -> Unit,
) {
    val x = LocalDaklyExtraColors.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current

    val shortPx = with(density) { 96.dp.toPx() }
    val longPx = with(density) { 176.dp.toPx() }

    var dragging by remember { androidx.compose.runtime.mutableStateOf(false) }
    var offset by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val animatedOffset by animateFloatAsState(targetValue = offset, label = "swipeOffset")

    fun actionFor(dx: Float): SwipeAction {
        val dirRight = dx > 0
        return when {
            abs(dx) >= longPx -> if (dirRight) longAction else longAction.also { }
            abs(dx) >= shortPx -> shortAction
            else -> SwipeAction.NONE
        }
    }

    fun colorFor(action: SwipeAction): Color = when (action) {
        SwipeAction.ARCHIVE -> x.swipeArchive
        SwipeAction.FLAG -> x.swipeFlag
        SwipeAction.TRASH -> x.swipeTrash
        SwipeAction.READ -> x.swipeRead
        SwipeAction.MOVE -> x.swipeMove
        SwipeAction.NONE -> Color.Transparent
    }

    val currentAction = actionFor(offset)

    Box(
        modifier = modifier
            .clip(clipShape)
            .background(if (currentAction == SwipeAction.NONE) Color.Transparent else colorFor(currentAction))
    ) {
        if (currentAction != SwipeAction.NONE) {
            Row(
                horizontalArrangement = if (offset > 0) Arrangement.Start else Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .matchParentSize()
                    .padding(horizontal = 20.dp),
            ) {
                if (offset > 0) {
                    Icon(swipeIcon(currentAction), contentDescription = swipeLabel(currentAction), tint = Color.White, modifier = Modifier.size(22.dp))
                    Text("  " + swipeLabel(currentAction), color = Color.White, style = MaterialTheme.typography.labelLarge)
                } else {
                    Text(swipeLabel(currentAction) + "  ", color = Color.White, style = MaterialTheme.typography.labelLarge)
                    Icon(swipeIcon(currentAction), contentDescription = swipeLabel(currentAction), tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(animatedOffset.roundToInt(), 0) }
                .pointerInput(enabled, shortAction, longAction) {
                    if (!enabled) return@pointerInput
                    detectHorizontalDragGestures(
                        onDragStart = { dragging = true },
                        onDragEnd = {
                            val a = actionFor(offset)
                            if (a != SwipeAction.NONE) {
                                haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                onAction(a)
                            }
                            offset = 0f
                            dragging = false
                        },
                        onDragCancel = { offset = 0f; dragging = false },
                    ) { change, dragAmount ->
                        change.consume()
                        offset = (offset + dragAmount).coerceIn(-longPx * 1.2f, longPx * 1.2f)
                        val a = actionFor(offset)
                        // haptic tick when crossing threshold
                    }
                }
        ) {
            content()
        }
    }
}

@Composable
private fun rememberSwipeColors(): Map<SwipeAction, Color> {
    val x = LocalDaklyExtraColors.current
    return remember {
        mapOf(
            SwipeAction.ARCHIVE to x.swipeArchive,
            SwipeAction.FLAG to x.swipeFlag,
            SwipeAction.TRASH to x.swipeTrash,
            SwipeAction.READ to x.swipeRead,
            SwipeAction.MOVE to x.swipeMove,
        )
    }
}

fun swipeIcon(action: SwipeAction): ImageVector = when (action) {
    SwipeAction.ARCHIVE -> IconsDakly.archive
    SwipeAction.FLAG -> IconsDakly.starFilled
    SwipeAction.TRASH -> IconsDakly.trash
    SwipeAction.READ -> IconsDakly.markRead
    SwipeAction.MOVE -> IconsDakly.move
    SwipeAction.NONE -> IconsDakly.close
}

fun swipeLabel(action: SwipeAction): String = when (action) {
    SwipeAction.ARCHIVE -> "Archive"
    SwipeAction.FLAG -> "Flag"
    SwipeAction.TRASH -> "Trash"
    SwipeAction.READ -> "Mark read"
    SwipeAction.MOVE -> "Move"
    SwipeAction.NONE -> ""
}
