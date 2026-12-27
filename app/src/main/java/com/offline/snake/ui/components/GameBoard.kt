package com.offline.snake.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.offline.snake.model.Direction
import com.offline.snake.model.GameStatus
import com.offline.snake.model.GridPoint
import com.offline.snake.model.SnakeGameState
import com.offline.snake.ui.theme.LocalSnakePalette
import com.offline.snake.ui.theme.SnakePalette
import com.offline.snake.viewmodel.BurstParticle
import kotlin.math.abs

@Composable
fun GameBoard(
    gameState: SnakeGameState,
    tickProgress: Float,
    particles: List<BurstParticle>,
    onSwipeDirection: (Direction) -> Unit,
    modifier: Modifier = Modifier,
    overlayContent: @Composable BoxScope.() -> Unit = {}
) {
    val palette = LocalSnakePalette.current
    val currentOnSwipe by rememberUpdatedState(onSwipeDirection)
    val swipeThresholdPx = with(LocalDensity.current) { 24.dp.toPx() }

    val infiniteTransition = rememberInfiniteTransition(label = "board_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "food_pulse"
    )
    val tonguePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "tongue_phase"
    )

    val outerShape = RoundedCornerShape(if (palette.isRetro) 12.dp else 22.dp)
    val innerShape = RoundedCornerShape(if (palette.isRetro) 6.dp else 16.dp)

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .shadow(
                elevation = if (palette.isDark) 14.dp else 8.dp,
                shape = outerShape,
                ambientColor = palette.boardBorder,
                spotColor = palette.boardBorder
            )
            .clip(outerShape)
            .background(palette.boardFrame)
            .border(width = 2.dp, color = palette.boardBorder, shape = outerShape)
            .padding(6.dp)
            .clip(innerShape)
            .pointerInput(swipeThresholdPx) {
                var accumX = 0f
                var accumY = 0f
                detectDragGestures(
                    onDragStart = {
                        accumX = 0f
                        accumY = 0f
                    },
                    onDragEnd = {
                        accumX = 0f
                        accumY = 0f
                    },
                    onDragCancel = {
                        accumX = 0f
                        accumY = 0f
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        accumX += dragAmount.x
                        accumY += dragAmount.y
                        val absX = abs(accumX)
                        val absY = abs(accumY)
                        if (maxOf(absX, absY) >= swipeThresholdPx) {
                            val dir = if (absX > absY) {
                                if (accumX > 0f) Direction.RIGHT else Direction.LEFT
                            } else {
                                if (accumY > 0f) Direction.DOWN else Direction.UP
                            }
                            currentOnSwipe(dir)
                            // Reset immediately so continuous multi-turn drags work without lifting
                            accumX = 0f
                            accumY = 0f
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cellW = size.width / gameState.gridWidth
            val cellH = size.height / gameState.gridHeight
            val cell = minOf(cellW, cellH)

            // 1. Alternating checkerboard grid
            for (y in 0 until gameState.gridHeight) {
                for (x in 0 until gameState.gridWidth) {
                    val color = if ((x + y) % 2 == 0) palette.tileLight else palette.tileDark
                    drawRect(
                        color = color,
                        topLeft = Offset(x * cellW, y * cellH),
                        size = Size(cellW + 0.5f, cellH + 0.5f)
                    )
                }
            }

            // 2. Obstacles
            drawObstacles(gameState.obstacles, cellW, cellH, palette)

            // 3. Normal apple
            gameState.food?.let { food ->
                drawFood(food, cellW, cellH, cell, pulse, palette)
            }

            // 4. Bonus golden fruit
            gameState.bonusFood?.let { bonus ->
                val remainingFraction =
                    (bonus.remainingTicks.toFloat() / bonus.maxTicks.toFloat()).coerceIn(0f, 1f)
                drawBonusFood(bonus.position, cellW, cellH, cell, pulse, remainingFraction, palette)
            }

            // 5. Snake body and head with safe interpolation (never interpolating across wrap jumps)
            val effectiveProgress = if (gameState.status == GameStatus.PLAYING) {
                tickProgress.coerceIn(0f, 1f)
            } else {
                1f
            }
            drawSnake(
                gameState = gameState,
                progress = effectiveProgress,
                cellW = cellW,
                cellH = cellH,
                cell = cell,
                tonguePhase = tonguePhase,
                palette = palette
            )

            // 6. Burst particles
            drawParticles(particles, cellW, cellH, cell, palette)
        }

        overlayContent()
    }
}

private fun DrawScope.drawObstacles(
    obstacles: Set<GridPoint>,
    cellW: Float,
    cellH: Float,
    palette: SnakePalette
) {
    val inset = minOf(cellW, cellH) * 0.08f
    val corner = CornerRadius(if (palette.isRetro) 1f else minOf(cellW, cellH) * 0.18f)
    for (pt in obstacles) {
        val left = pt.x * cellW + inset
        val top = pt.y * cellH + inset
        val w = cellW - inset * 2
        val h = cellH - inset * 2

        drawRoundRect(
            color = palette.obstacleShadow,
            topLeft = Offset(left, top + inset * 0.5f),
            size = Size(w, h),
            cornerRadius = corner
        )
        drawRoundRect(
            color = palette.obstacleFill,
            topLeft = Offset(left, top),
            size = Size(w, h - inset * 0.5f),
            cornerRadius = corner
        )
        drawRoundRect(
            color = palette.obstacleHighlight,
            topLeft = Offset(left + w * 0.15f, top + h * 0.12f),
            size = Size(w * 0.7f, h * 0.2f),
            cornerRadius = CornerRadius(corner.x * 0.5f)
        )
    }
}

private fun DrawScope.drawFood(
    food: GridPoint,
    cellW: Float,
    cellH: Float,
    cell: Float,
    pulse: Float,
    palette: SnakePalette
) {
    val center = Offset((food.x + 0.5f) * cellW, (food.y + 0.5f) * cellH)
    if (palette.isRetro) {
        val pad = cell * (0.14f + 0.04f * pulse)
        val innerPad = cell * 0.31f
        drawRect(
            color = palette.food,
            topLeft = Offset(food.x * cellW + pad, food.y * cellH + pad),
            size = Size(cellW - pad * 2, cellH - pad * 2)
        )
        drawRect(
            color = palette.tileLight,
            topLeft = Offset(food.x * cellW + innerPad, food.y * cellH + innerPad),
            size = Size(cellW - innerPad * 2, cellH - innerPad * 2)
        )
        return
    }

    val radius = cell * (0.33f + 0.045f * pulse)
    val glowRadius = cell * (0.55f + 0.12f * pulse)

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(palette.foodGlow, Color.Transparent),
            center = center,
            radius = glowRadius
        ),
        radius = glowRadius,
        center = center
    )

    drawCircle(
        color = palette.food,
        radius = radius,
        center = center
    )

    // Apple specular highlight
    drawCircle(
        color = Color.White.copy(alpha = 0.45f),
        radius = radius * 0.28f,
        center = Offset(center.x - radius * 0.3f, center.y - radius * 0.3f)
    )

    // Small stem and leaf
    drawLine(
        color = palette.foodLeaf,
        start = Offset(center.x, center.y - radius * 0.85f),
        end = Offset(center.x + radius * 0.22f, center.y - radius * 1.25f),
        strokeWidth = cell * 0.07f,
        cap = StrokeCap.Round
    )
    drawOval(
        color = palette.foodLeaf,
        topLeft = Offset(center.x + radius * 0.05f, center.y - radius * 1.32f),
        size = Size(radius * 0.55f, radius * 0.3f)
    )
}

private fun DrawScope.drawBonusFood(
    pos: GridPoint,
    cellW: Float,
    cellH: Float,
    cell: Float,
    pulse: Float,
    remainingFraction: Float,
    palette: SnakePalette
) {
    val center = Offset((pos.x + 0.5f) * cellW, (pos.y + 0.5f) * cellH)
    val radius = cell * (0.36f + 0.05f * pulse)
    val glowRadius = cell * (0.64f + 0.15f * pulse)

    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(palette.bonusGlow, Color.Transparent),
            center = center,
            radius = glowRadius
        ),
        radius = glowRadius,
        center = center
    )

    // Circular countdown arc around bonus fruit
    val arcSize = cell * 0.92f
    drawArc(
        color = palette.bonusFood.copy(alpha = if (palette.isRetro) 0.9f else 0.85f),
        startAngle = -90f,
        sweepAngle = 360f * remainingFraction,
        useCenter = false,
        topLeft = Offset(center.x - arcSize / 2f, center.y - arcSize / 2f),
        size = Size(arcSize, arcSize),
        style = Stroke(width = cell * 0.085f, cap = StrokeCap.Round)
    )

    if (palette.isRetro) {
        val side = cell * 0.5f
        drawRect(
            color = palette.bonusFood,
            topLeft = Offset(center.x - side / 2f, center.y - side / 2f),
            size = Size(side, side)
        )
    } else {
        drawCircle(
            color = palette.bonusFood,
            radius = radius,
            center = center
        )
        drawCircle(
            color = Color.White.copy(alpha = 0.65f),
            radius = radius * 0.32f,
            center = Offset(center.x - radius * 0.28f, center.y - radius * 0.28f)
        )
    }
}

private fun DrawScope.drawSnake(
    gameState: SnakeGameState,
    progress: Float,
    cellW: Float,
    cellH: Float,
    cell: Float,
    tonguePhase: Float,
    palette: SnakePalette
) {
    val currSnake = gameState.snake
    val prevSnake = gameState.previousSnake
    if (currSnake.isEmpty()) return

    val visualPoints = List(currSnake.size) { index ->
        val curr = currSnake[index]
        val prev = prevSnake.getOrNull(index) ?: curr
        val manhattan = abs(curr.x - prev.x) + abs(curr.y - prev.y)
        // Only interpolate adjacent 1-cell moves; snap directly on wrap-around jumps
        val vx = if (manhattan == 1) prev.x + (curr.x - prev.x) * progress else curr.x.toFloat()
        val vy = if (manhattan == 1) prev.y + (curr.y - prev.y) * progress else curr.y.toFloat()
        Offset((vx + 0.5f) * cellW, (vy + 0.5f) * cellH)
    }

    if (palette.isRetro) {
        val pad = cell * 0.09f
        val sizePx = Size(cellW - pad * 2, cellH - pad * 2)
        for (i in currSnake.indices.reversed()) {
            val pt = visualPoints[i]
            val t = if (currSnake.size > 1) i.toFloat() / (currSnake.size - 1) else 0f
            val color = if (i == 0) palette.snakeHead else lerp(palette.snakeBodyStart, palette.snakeBodyEnd, t)
            drawRect(
                color = color,
                topLeft = Offset(pt.x - sizePx.width / 2f, pt.y - sizePx.height / 2f),
                size = sizePx
            )
            if (i == 0) {
                drawEyes(pt, gameState.direction, cell * 0.9f, palette)
            }
        }
        return
    }

    val denom = (visualPoints.size - 1).coerceAtLeast(1).toFloat()

    // Draw connected tapered body segments from tail to head
    for (i in visualPoints.lastIndex downTo 1) {
        val p1 = visualPoints[i]
        val p2 = visualPoints[i - 1]
        val distX = abs(p1.x - p2.x)
        val distY = abs(p1.y - p2.y)
        val t = i / denom
        val segColor = lerp(palette.snakeBodyStart, palette.snakeBodyEnd, t)
        val strokeWidth = cell * (0.82f - 0.20f * t)

        // Do not draw connecting line across wrap-around teleport edges
        val isAdjacent = distX <= cellW * 1.6f && distY <= cellH * 1.6f
        if (isAdjacent) {
            drawLine(
                color = palette.snakeOutline,
                start = p1,
                end = p2,
                strokeWidth = strokeWidth + cell * 0.09f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = segColor,
                start = p1,
                end = p2,
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        } else {
            drawCircle(color = palette.snakeOutline, radius = (strokeWidth + cell * 0.09f) / 2f, center = p1)
            drawCircle(color = segColor, radius = strokeWidth / 2f, center = p1)
        }
    }

    // Head + animated tongue + directional eyes
    val headCenter = visualPoints.first()
    val headRadius = cell * 0.44f

    if (gameState.status == GameStatus.PLAYING && tonguePhase > 0.72f) {
        val dir = gameState.direction
        val tongueLen = cell * (0.28f + 0.14f * ((tonguePhase - 0.72f) / 0.28f))
        val start = Offset(
            headCenter.x + dir.dx * headRadius * 0.85f,
            headCenter.y + dir.dy * headRadius * 0.85f
        )
        val tip = Offset(
            start.x + dir.dx * tongueLen,
            start.y + dir.dy * tongueLen
        )
        val perpX = -dir.dy.toFloat()
        val perpY = dir.dx.toFloat()
        val forkLen = cell * 0.11f
        drawLine(
            color = palette.tongue,
            start = start,
            end = tip,
            strokeWidth = cell * 0.07f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = palette.tongue,
            start = tip,
            end = Offset(tip.x + dir.dx * forkLen + perpX * forkLen * 0.8f, tip.y + dir.dy * forkLen + perpY * forkLen * 0.8f),
            strokeWidth = cell * 0.05f,
            cap = StrokeCap.Round
        )
        drawLine(
            color = palette.tongue,
            start = tip,
            end = Offset(tip.x + dir.dx * forkLen - perpX * forkLen * 0.8f, tip.y + dir.dy * forkLen - perpY * forkLen * 0.8f),
            strokeWidth = cell * 0.05f,
            cap = StrokeCap.Round
        )
    }

    drawCircle(
        color = palette.snakeOutline,
        radius = headRadius + cell * 0.045f,
        center = headCenter
    )
    drawCircle(
        color = palette.snakeHead,
        radius = headRadius,
        center = headCenter
    )
    drawEyes(headCenter, gameState.direction, cell, palette)
}

private fun DrawScope.drawEyes(
    headCenter: Offset,
    direction: Direction,
    cell: Float,
    palette: SnakePalette
) {
    val forwardOffset = cell * 0.14f
    val sideOffset = cell * 0.16f
    val perpX = -direction.dy.toFloat()
    val perpY = direction.dx.toFloat()

    val eye1 = Offset(
        headCenter.x + direction.dx * forwardOffset + perpX * sideOffset,
        headCenter.y + direction.dy * forwardOffset + perpY * sideOffset
    )
    val eye2 = Offset(
        headCenter.x + direction.dx * forwardOffset - perpX * sideOffset,
        headCenter.y + direction.dy * forwardOffset - perpY * sideOffset
    )
    val eyeRadius = cell * 0.088f
    drawCircle(color = palette.snakeEye, radius = eyeRadius, center = eye1)
    drawCircle(color = palette.snakeEye, radius = eyeRadius, center = eye2)
    drawCircle(
        color = palette.snakeEyeHighlight,
        radius = eyeRadius * 0.42f,
        center = Offset(eye1.x - eyeRadius * 0.25f, eye1.y - eyeRadius * 0.25f)
    )
    drawCircle(
        color = palette.snakeEyeHighlight,
        radius = eyeRadius * 0.42f,
        center = Offset(eye2.x - eyeRadius * 0.25f, eye2.y - eyeRadius * 0.25f)
    )
}

private fun DrawScope.drawParticles(
    particles: List<BurstParticle>,
    cellW: Float,
    cellH: Float,
    cell: Float,
    palette: SnakePalette
) {
    for (p in particles) {
        val alpha = (p.life / p.maxLife).coerceIn(0f, 1f)
        val color = (if (p.isBonus) palette.bonusFood else palette.food).copy(alpha = alpha)
        val radius = cell * (0.06f + 0.11f * alpha)
        drawCircle(
            color = color,
            radius = radius,
            center = Offset(p.x * cellW, p.y * cellH)
        )
    }
}
