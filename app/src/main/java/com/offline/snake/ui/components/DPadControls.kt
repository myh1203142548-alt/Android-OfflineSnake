package com.offline.snake.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.offline.snake.model.Direction
import com.offline.snake.model.GameStatus
import com.offline.snake.ui.theme.LocalSnakePalette

@Composable
fun DPadControls(
    status: GameStatus,
    hapticsEnabled: Boolean,
    onDirection: (Direction) -> Unit,
    onCenterAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.height(172.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        DPadButton(
            icon = Icons.Rounded.KeyboardArrowUp,
            description = "向上",
            hapticsEnabled = hapticsEnabled,
            onPress = { onDirection(Direction.UP) },
            modifier = Modifier.size(width = 68.dp, height = 52.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            DPadButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                description = "向左",
                hapticsEnabled = hapticsEnabled,
                onPress = { onDirection(Direction.LEFT) },
                modifier = Modifier.size(width = 68.dp, height = 52.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            CenterActionButton(
                status = status,
                hapticsEnabled = hapticsEnabled,
                onPress = onCenterAction
            )
            Spacer(modifier = Modifier.width(8.dp))
            DPadButton(
                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                description = "向右",
                hapticsEnabled = hapticsEnabled,
                onPress = { onDirection(Direction.RIGHT) },
                modifier = Modifier.size(width = 68.dp, height = 52.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        DPadButton(
            icon = Icons.Rounded.KeyboardArrowDown,
            description = "向下",
            hapticsEnabled = hapticsEnabled,
            onPress = { onDirection(Direction.DOWN) },
            modifier = Modifier.size(width = 68.dp, height = 52.dp)
        )
    }
}

@Composable
private fun DPadButton(
    icon: ImageVector,
    description: String,
    hapticsEnabled: Boolean,
    onPress: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalSnakePalette.current
    val haptic = LocalHapticFeedback.current
    val currentOnPress by rememberUpdatedState(onPress)
    val currentHaptics by rememberUpdatedState(hapticsEnabled)
    var pressed by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (pressed) palette.dpadButtonPressed else palette.dpadButton,
        border = BorderStroke(1.dp, if (pressed) palette.accent else palette.border),
        shadowElevation = if (pressed) 0.dp else 3.dp,
        modifier = modifier
            .semantics {
                contentDescription = description
                role = Role.Button
                onClick {
                    currentOnPress()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    if (currentHaptics) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    // Fire immediately on press-down for crisp zero-latency direction turns
                    currentOnPress()
                    waitForUpOrCancellation()
                    pressed = false
                }
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (pressed) palette.onAccent else palette.dpadIcon,
                modifier = Modifier.size(34.dp)
            )
        }
    }
}

@Composable
private fun CenterActionButton(
    status: GameStatus,
    hapticsEnabled: Boolean,
    onPress: () -> Unit
) {
    val palette = LocalSnakePalette.current
    val haptic = LocalHapticFeedback.current
    val currentOnPress by rememberUpdatedState(onPress)
    val currentHaptics by rememberUpdatedState(hapticsEnabled)
    var pressed by remember { mutableStateOf(false) }

    val (icon, desc) = when (status) {
        GameStatus.PLAYING -> Icons.Rounded.Pause to "暂停"
        GameStatus.PAUSED -> Icons.Rounded.PlayArrow to "继续"
        GameStatus.READY -> Icons.Rounded.PlayArrow to "开始"
        GameStatus.GAME_OVER, GameStatus.VICTORY -> Icons.Rounded.Refresh to "重新开始"
    }

    Surface(
        shape = CircleShape,
        color = if (pressed) palette.accent else palette.surfaceElevated,
        border = BorderStroke(1.5.dp, palette.accent.copy(alpha = 0.7f)),
        shadowElevation = if (pressed) 0.dp else 2.dp,
        modifier = Modifier
            .size(52.dp)
            .semantics {
                contentDescription = desc
                role = Role.Button
                onClick {
                    currentOnPress()
                    true
                }
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    pressed = true
                    if (currentHaptics) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    currentOnPress()
                    waitForUpOrCancellation()
                    pressed = false
                }
            }
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (pressed) palette.onAccent else palette.accent,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}
