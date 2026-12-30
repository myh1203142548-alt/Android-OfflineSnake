package com.offline.snake.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offline.snake.model.GameEndReason
import com.offline.snake.model.GameStatus
import com.offline.snake.model.SavedGameSession
import com.offline.snake.model.SnakeGameState
import com.offline.snake.ui.theme.LocalSnakePalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BoardOverlay(
    gameState: SnakeGameState,
    isNewRecordLive: Boolean,
    savedGame: SavedGameSession?,
    isRestoredSession: Boolean,
    resumeCountdown: Int?,
    onStart: () -> Unit,
    onResume: () -> Unit,
    onResumeSavedGame: () -> Unit,
    onRestart: () -> Unit,
    onOpenSettings: () -> Unit
) {
    if (gameState.status == GameStatus.PLAYING) return

    val palette = LocalSnakePalette.current

    // Unobstructed floating 3-2-1 countdown so the player sees the snake and obstacles clearly
    if (resumeCountdown != null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.overlayScrim.copy(alpha = 0.25f)),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Surface(
                    shape = CircleShape,
                    color = palette.surface.copy(alpha = 0.92f),
                    border = BorderStroke(2.5.dp, palette.accent),
                    shadowElevation = 10.dp,
                    modifier = Modifier.size(86.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = resumeCountdown.toString(),
                            color = palette.accent,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = palette.surface.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, palette.border)
                ) {
                    Text(
                        text = "朝向：${gameState.direction.chineseLabel()}",
                        color = palette.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }
        }
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.overlayScrim)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = palette.surface.copy(alpha = 0.96f),
            border = BorderStroke(
                width = 1.5.dp,
                color = when {
                    gameState.status == GameStatus.VICTORY -> palette.gold
                    gameState.status == GameStatus.GAME_OVER -> palette.danger.copy(alpha = 0.8f)
                    gameState.status == GameStatus.PAUSED && isRestoredSession -> palette.accent.copy(alpha = 0.85f)
                    else -> palette.border
                }
            ),
            shadowElevation = 10.dp,
            modifier = Modifier.widthIn(min = 220.dp, max = 290.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                when (gameState.status) {
                    GameStatus.READY -> ReadyOverlayContent(
                        gameState = gameState,
                        savedGame = savedGame,
                        onStart = onStart,
                        onResumeSavedGame = onResumeSavedGame
                    )
                    GameStatus.PAUSED -> PausedOverlayContent(
                        gameState = gameState,
                        savedGame = savedGame,
                        isRestoredSession = isRestoredSession,
                        onResume = onResume,
                        onRestart = onRestart,
                        onOpenSettings = onOpenSettings
                    )
                    GameStatus.GAME_OVER -> GameOverOverlayContent(
                        gameState = gameState,
                        isNewRecordLive = isNewRecordLive,
                        onRestart = onRestart,
                        onOpenSettings = onOpenSettings
                    )
                    GameStatus.VICTORY -> VictoryOverlayContent(
                        gameState = gameState,
                        isNewRecordLive = isNewRecordLive,
                        onRestart = onRestart
                    )
                    GameStatus.PLAYING -> Unit
                }
            }
        }
    }
}

@Composable
private fun ReadyOverlayContent(
    gameState: SnakeGameState,
    savedGame: SavedGameSession?,
    onStart: () -> Unit,
    onResumeSavedGame: () -> Unit
) {
    val palette = LocalSnakePalette.current
    Text(
        text = "贪吃蛇",
        color = palette.textPrimary,
        fontSize = 26.sp,
        fontWeight = FontWeight.ExtraBold
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = "${gameState.mode.label} · ${gameState.difficulty.label}",
        color = palette.accent,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = gameState.mode.description,
        color = palette.textSecondary,
        fontSize = 12.sp,
        textAlign = TextAlign.Center
    )
    Spacer(modifier = Modifier.height(16.dp))
    Button(
        onClick = onStart,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.accent,
            contentColor = palette.onAccent
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.PlayArrow,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = "开始游戏", fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
    if (savedGame != null) {
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = onResumeSavedGame,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.2.dp, palette.accent.copy(alpha = 0.8f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = Icons.Rounded.Restore,
                contentDescription = null,
                tint = palette.accent,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = "继续上次残局（${savedGame.mode.label} · ${savedGame.score}分）",
                color = palette.accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
        }
    }
    Spacer(modifier = Modifier.height(10.dp))
    Text(
        text = "滑动棋盘或按方向键开始",
        color = palette.textSecondary,
        fontSize = 11.sp
    )
}

@Composable
private fun PausedOverlayContent(
    gameState: SnakeGameState,
    savedGame: SavedGameSession?,
    isRestoredSession: Boolean,
    onResume: () -> Unit,
    onRestart: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalSnakePalette.current
    Icon(
        imageVector = if (isRestoredSession) Icons.Rounded.Restore else Icons.Rounded.Pause,
        contentDescription = null,
        tint = palette.accent,
        modifier = Modifier.size(30.dp)
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = if (isRestoredSession) "未完残局" else "游戏暂停",
        color = palette.textPrimary,
        fontSize = 22.sp,
        fontWeight = FontWeight.ExtraBold
    )

    if (isRestoredSession) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "${gameState.mode.label} · ${gameState.difficulty.label}",
            color = palette.accent,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "${gameState.score} 分 · 长度 ${gameState.snake.size}",
            color = palette.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "当前朝向：${gameState.direction.chineseLabel()}",
            color = palette.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium
        )
        if (savedGame != null && savedGame.savedAt > 0L) {
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "保存于 ${formatSavedAt(savedGame.savedAt)}",
                color = palette.textSecondary,
                fontSize = 10.sp
            )
        }
    }

    Spacer(modifier = Modifier.height(14.dp))
    Button(
        onClick = onResume,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.accent,
            contentColor = palette.onAccent
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
    ) {
        Icon(imageVector = Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = if (isRestoredSession) "继续残局" else "继续游戏",
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )
    }
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OutlinedButton(
            onClick = onRestart,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Rounded.Refresh,
                contentDescription = null,
                tint = palette.textPrimary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = if (isRestoredSession) "新局" else "重开",
                color = palette.textPrimary,
                fontSize = 13.sp
            )
        }
        OutlinedButton(
            onClick = onOpenSettings,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, palette.border),
            modifier = Modifier.weight(1f)
        ) {
            Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = null,
                tint = palette.textPrimary,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(text = "设置", color = palette.textPrimary, fontSize = 13.sp)
        }
    }
    if (!isRestoredSession) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "已自动保存残局",
            color = palette.textSecondary,
            fontSize = 10.sp
        )
    }
}

@Composable
private fun GameOverOverlayContent(
    gameState: SnakeGameState,
    isNewRecordLive: Boolean,
    onRestart: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalSnakePalette.current
    val reasonText = when (gameState.endReason) {
        GameEndReason.HIT_WALL -> "撞到墙壁了"
        GameEndReason.HIT_SELF -> "撞到自己了"
        GameEndReason.HIT_OBSTACLE -> "撞到障碍物了"
        else -> "游戏结束"
    }

    Text(
        text = "游戏结束",
        color = palette.danger,
        fontSize = 23.sp,
        fontWeight = FontWeight.ExtraBold
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = reasonText,
        color = palette.textSecondary,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium
    )
    Spacer(modifier = Modifier.height(10.dp))

    if (isNewRecordLive) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = palette.gold.copy(alpha = 0.16f),
            border = BorderStroke(1.dp, palette.gold)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = null,
                    tint = palette.gold,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = "新纪录!",
                    color = palette.gold,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }

    Text(
        text = "${gameState.score}",
        color = palette.textPrimary,
        fontSize = 36.sp,
        fontWeight = FontWeight.ExtraBold
    )
    Text(
        text = "长度 ${gameState.snake.size} · 苹果 ${gameState.applesEaten}" +
            if (gameState.bonusEaten > 0) " · 金果 ${gameState.bonusEaten}" else "",
        color = palette.textSecondary,
        fontSize = 12.sp
    )
    Spacer(modifier = Modifier.height(16.dp))
    Button(
        onClick = onRestart,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.accent,
            contentColor = palette.onAccent
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
    ) {
        Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = "再来一局", fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedButton(
        onClick = onOpenSettings,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(text = "切换模式", color = palette.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun VictoryOverlayContent(
    gameState: SnakeGameState,
    isNewRecordLive: Boolean,
    onRestart: () -> Unit
) {
    val palette = LocalSnakePalette.current
    Icon(
        imageVector = Icons.Rounded.EmojiEvents,
        contentDescription = null,
        tint = palette.gold,
        modifier = Modifier.size(38.dp)
    )
    Spacer(modifier = Modifier.height(6.dp))
    Text(
        text = "完美通关!",
        color = palette.gold,
        fontSize = 24.sp,
        fontWeight = FontWeight.ExtraBold
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = if (isNewRecordLive) "恭喜刷新最高纪录！" else "你已填满整个棋盘！",
        color = palette.textSecondary,
        fontSize = 12.sp
    )
    Spacer(modifier = Modifier.height(12.dp))
    Text(
        text = "${gameState.score}",
        color = palette.textPrimary,
        fontSize = 36.sp,
        fontWeight = FontWeight.ExtraBold
    )
    Text(
        text = "最终长度 ${gameState.snake.size} · 苹果 ${gameState.applesEaten}",
        color = palette.textSecondary,
        fontSize = 12.sp
    )
    Spacer(modifier = Modifier.height(16.dp))
    Button(
        onClick = onRestart,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.gold,
            contentColor = palette.background
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
    ) {
        Icon(imageVector = Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(text = "再来一局", fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

private fun formatSavedAt(ms: Long): String {
    return SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(ms))
}
