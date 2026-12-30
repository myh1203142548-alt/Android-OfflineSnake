package com.offline.snake.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.offline.snake.model.GameSettings
import com.offline.snake.model.GameStatus
import com.offline.snake.model.HighScoreStats
import com.offline.snake.model.SavedGameSession
import com.offline.snake.model.SnakeGameState
import com.offline.snake.ui.theme.LocalSnakePalette

@Composable
fun TopHud(
    gameState: SnakeGameState,
    settings: GameSettings,
    stats: HighScoreStats,
    isNewRecordLive: Boolean,
    isRestoredSession: Boolean,
    resumeCountdown: Int?,
    savedGame: SavedGameSession?,
    onToggleSound: () -> Unit,
    onTogglePause: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalSnakePalette.current
    val bestToShow = maxOf(stats.currentModeBest, gameState.score)
    val speedLevel = (gameState.applesEaten / 5) + 1

    Column(modifier = modifier.fillMaxWidth()) {
        // Header row: Mode/Difficulty pill + Sound / Pause / Settings buttons
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = palette.surfaceElevated,
                border = BorderStroke(1.dp, palette.border),
                modifier = Modifier
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenSettings)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${settings.mode.label} · ${settings.difficulty.label}",
                        color = palette.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                HudIconButton(
                    icon = Icons.Rounded.Save,
                    description = "数据备份与战绩",
                    onClick = onOpenBackup,
                    activeTint = palette.accent
                )
                HudIconButton(
                    icon = if (settings.soundEnabled) {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    } else {
                        Icons.AutoMirrored.Rounded.VolumeOff
                    },
                    description = if (settings.soundEnabled) "关闭音效" else "开启音效",
                    onClick = onToggleSound,
                    activeTint = if (settings.soundEnabled) palette.textPrimary else palette.textSecondary
                )
                val isPlaying = gameState.status == GameStatus.PLAYING
                HudIconButton(
                    icon = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    description = if (isPlaying) "暂停游戏" else "继续或开始游戏",
                    onClick = onTogglePause,
                    activeTint = palette.accent
                )
                HudIconButton(
                    icon = Icons.Rounded.Settings,
                    description = "打开设置",
                    onClick = onOpenSettings,
                    activeTint = palette.textPrimary
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Score cards row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(1.dp, palette.border)
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Text(
                        text = "当前得分",
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = gameState.score.toString(),
                            color = palette.textPrimary,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            lineHeight = 28.sp
                        )
                        Text(
                            text = "长${gameState.snake.size} · Lv.$speedLevel",
                            color = palette.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(bottom = 3.dp)
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(16.dp),
                color = palette.surface,
                border = BorderStroke(
                    width = if (isNewRecordLive) 1.5.dp else 1.dp,
                    color = if (isNewRecordLive) palette.gold else palette.border
                )
            ) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = null,
                            tint = palette.gold,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isNewRecordLive) "新纪录" else "最高纪录",
                            color = if (isNewRecordLive) palette.gold else palette.textSecondary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = bestToShow.toString(),
                        color = if (isNewRecordLive) palette.gold else palette.textPrimary,
                        fontSize = 26.sp,
                        fontWeight = FontWeight.ExtraBold,
                        lineHeight = 28.sp
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Fixed-height 26dp status strip prevents any vertical layout jump when bonus fruit spawns
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(26.dp),
            contentAlignment = Alignment.Center
        ) {
            val bonus = gameState.bonusFood
            if (bonus != null && gameState.status != GameStatus.GAME_OVER && gameState.status != GameStatus.VICTORY) {
                val fraction = (bonus.remainingTicks.toFloat() / bonus.maxTicks.toFloat()).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(13.dp))
                        .background(palette.surfaceElevated)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Star,
                        contentDescription = null,
                        tint = palette.gold,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "限时金果 +30",
                        color = palette.gold,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .weight(1f)
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp)),
                        color = palette.gold,
                        trackColor = palette.border,
                        strokeCap = StrokeCap.Round
                    )
                }
            } else {
                val hint = when {
                    resumeCountdown != null -> "准备继续 · $resumeCountdown..."
                    gameState.status == GameStatus.PAUSED && isRestoredSession ->
                        "已载入上次残局 · 点击「继续残局」恢复对局"
                    gameState.status == GameStatus.READY && savedGame != null ->
                        "存在未完残局（${savedGame.mode.label} · ${savedGame.score}分）"
                    gameState.status == GameStatus.READY -> "离线单机 · 滑动棋盘或点击方向键开始"
                    gameState.status == GameStatus.PLAYING -> "已吃 ${gameState.applesEaten} 个苹果 · 离线运行中"
                    gameState.status == GameStatus.PAUSED -> "游戏已暂停 · 残局已自动保存"
                    gameState.status == GameStatus.GAME_OVER -> "本局结束 · 再来一局刷新纪录"
                    gameState.status == GameStatus.VICTORY -> "恭喜！你已填满整个棋盘"
                    else -> ""
                }
                Text(
                    text = hint,
                    color = if (resumeCountdown != null) palette.accent else palette.textSecondary,
                    fontSize = 12.sp,
                    fontWeight = if (resumeCountdown != null) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun HudIconButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    activeTint: androidx.compose.ui.graphics.Color
) {
    val palette = LocalSnakePalette.current
    Surface(
        shape = CircleShape,
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.border),
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = activeTint,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
