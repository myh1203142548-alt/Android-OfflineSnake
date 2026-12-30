package com.offline.snake.engine

import com.offline.snake.model.BonusFood
import com.offline.snake.model.Difficulty
import com.offline.snake.model.Direction
import com.offline.snake.model.GameEndReason
import com.offline.snake.model.GameMode
import com.offline.snake.model.GameStatus
import com.offline.snake.model.GridPoint
import com.offline.snake.model.SavedGameSession
import com.offline.snake.model.SnakeGameState
import com.offline.snake.model.StepResult
import com.offline.snake.model.TickEvent
import kotlin.random.Random

class SnakeEngine(
    val gridWidth: Int = DEFAULT_GRID_SIZE,
    val gridHeight: Int = DEFAULT_GRID_SIZE,
    private val random: Random = Random.Default
) {
    private val pendingDirections: ArrayDeque<Direction> = ArrayDeque()

    var currentState: SnakeGameState
        private set

    init {
        require(gridWidth >= 4 && gridHeight >= 4) {
            "Grid must be at least 4x4, got ${gridWidth}x${gridHeight}"
        }
        currentState = createInitialState(GameMode.CLASSIC, Difficulty.NORMAL)
    }

    fun reset(
        mode: GameMode = currentState.mode,
        difficulty: Difficulty = currentState.difficulty
    ): SnakeGameState {
        pendingDirections.clear()
        currentState = createInitialState(mode, difficulty)
        return currentState
    }

    fun startIfReady(): SnakeGameState {
        if (currentState.status == GameStatus.READY) {
            currentState = currentState.copy(status = GameStatus.PLAYING)
        }
        return currentState
    }

    fun pause(): SnakeGameState {
        if (currentState.status == GameStatus.PLAYING) {
            currentState = currentState.copy(status = GameStatus.PAUSED)
        }
        return currentState
    }

    fun resume(): SnakeGameState {
        if (currentState.status == GameStatus.PAUSED) {
            currentState = currentState.copy(status = GameStatus.PLAYING)
        }
        return currentState
    }

    fun handleDirectionInput(direction: Direction): Boolean {
        return when (currentState.status) {
            GameStatus.READY -> {
                if (direction.isOpposite(currentState.direction)) {
                    false
                } else {
                    currentState = currentState.copy(status = GameStatus.PLAYING)
                    if (direction != currentState.direction) {
                        enqueueDirection(direction)
                    } else {
                        true
                    }
                }
            }
            GameStatus.PLAYING -> enqueueDirection(direction)
            GameStatus.PAUSED, GameStatus.GAME_OVER, GameStatus.VICTORY -> false
        }
    }

    fun enqueueDirection(direction: Direction): Boolean {
        if (pendingDirections.size >= MAX_PENDING_DIRECTIONS) return false
        val referenceDirection = pendingDirections.lastOrNull() ?: currentState.direction
        if (direction == referenceDirection || direction.isOpposite(referenceDirection)) {
            return false
        }
        pendingDirections.addLast(direction)
        return true
    }

    fun step(): StepResult {
        val state = currentState
        if (state.status != GameStatus.PLAYING) {
            return StepResult(state = state, event = TickEvent.NONE)
        }

        val nextDirection = if (pendingDirections.isNotEmpty()) {
            val candidate = pendingDirections.removeFirst()
            if (candidate.isOpposite(state.direction)) state.direction else candidate
        } else {
            state.direction
        }

        val head = state.snake.first()
        var nextX = head.x + nextDirection.dx
        var nextY = head.y + nextDirection.dy

        if (state.mode == GameMode.WRAP) {
            nextX = (nextX + gridWidth) % gridWidth
            nextY = (nextY + gridHeight) % gridHeight
        } else if (nextX !in 0 until gridWidth || nextY !in 0 until gridHeight) {
            val ended = state.copy(
                direction = nextDirection,
                status = GameStatus.GAME_OVER,
                endReason = GameEndReason.HIT_WALL
            )
            currentState = ended
            return StepResult(state = ended, event = TickEvent.GAME_OVER, eventPosition = head)
        }

        val nextHead = GridPoint(nextX, nextY)

        if (nextHead in state.obstacles) {
            val ended = state.copy(
                direction = nextDirection,
                status = GameStatus.GAME_OVER,
                endReason = GameEndReason.HIT_OBSTACLE
            )
            currentState = ended
            return StepResult(state = ended, event = TickEvent.GAME_OVER, eventPosition = head)
        }

        val ateNormal = state.food != null && nextHead == state.food
        val ateBonus = state.bonusFood != null && nextHead == state.bonusFood.position
        val grew = ateNormal || ateBonus

        // When not growing, the tail vacates its cell on this exact tick so chasing tail is legal.
        val bodyToCheck = if (grew) state.snake else state.snake.dropLast(1)
        if (nextHead in bodyToCheck) {
            val ended = state.copy(
                direction = nextDirection,
                status = GameStatus.GAME_OVER,
                endReason = GameEndReason.HIT_SELF
            )
            currentState = ended
            return StepResult(state = ended, event = TickEvent.GAME_OVER, eventPosition = nextHead)
        }

        val newSnake = if (grew) {
            listOf(nextHead) + state.snake
        } else {
            listOf(nextHead) + state.snake.dropLast(1)
        }

        var newScore = state.score
        var newApplesEaten = state.applesEaten
        var newBonusEaten = state.bonusEaten
        var newFood = state.food
        var newBonusFood = state.bonusFood
        var newTickIntervalMs = state.tickIntervalMs
        var event = TickEvent.MOVED
        var eventPosition: GridPoint? = null

        if (ateNormal) {
            newScore += NORMAL_FOOD_POINTS
            newApplesEaten += 1
            event = TickEvent.ATE_FOOD
            eventPosition = nextHead
            newTickIntervalMs = calculateTickIntervalMs(state.difficulty, newApplesEaten)

            val freeCells = findFreeCells(newSnake, state.obstacles)
            if (freeCells.isEmpty()) {
                val victoryState = state.copy(
                    snake = newSnake,
                    previousSnake = state.snake,
                    direction = nextDirection,
                    food = null,
                    bonusFood = null,
                    score = newScore,
                    applesEaten = newApplesEaten,
                    bonusEaten = newBonusEaten,
                    tickIntervalMs = newTickIntervalMs,
                    status = GameStatus.VICTORY,
                    endReason = GameEndReason.BOARD_FULL
                )
                currentState = victoryState
                return StepResult(
                    state = victoryState,
                    event = TickEvent.VICTORY,
                    eventPosition = nextHead
                )
            }

            val cellsAvoidingBonus = if (newBonusFood != null) {
                freeCells.filter { it != newBonusFood?.position }
            } else {
                freeCells
            }
            if (cellsAvoidingBonus.isNotEmpty()) {
                newFood = cellsAvoidingBonus[random.nextInt(cellsAvoidingBonus.size)]
            } else {
                // Only cell left is where bonus fruit sits; replace bonus with normal food.
                newBonusFood = null
                newFood = freeCells[random.nextInt(freeCells.size)]
            }

            if (newApplesEaten % BONUS_SPAWN_EVERY_APPLES == 0 && newBonusFood == null) {
                val bonusCandidates = freeCells.filter { it != newFood }
                if (bonusCandidates.isNotEmpty()) {
                    val bonusPos = bonusCandidates[random.nextInt(bonusCandidates.size)]
                    newBonusFood = BonusFood(
                        position = bonusPos,
                        remainingTicks = BONUS_LIFETIME_TICKS,
                        maxTicks = BONUS_LIFETIME_TICKS
                    )
                }
            }
        } else if (ateBonus) {
            newScore += BONUS_FOOD_POINTS
            newBonusEaten += 1
            newBonusFood = null
            event = TickEvent.ATE_BONUS
            eventPosition = nextHead
        } else if (newBonusFood != null) {
            val remaining = newBonusFood.remainingTicks - 1
            newBonusFood = if (remaining <= 0) {
                null
            } else {
                newBonusFood.copy(remainingTicks = remaining)
            }
        }

        val updated = state.copy(
            snake = newSnake,
            previousSnake = state.snake,
            direction = nextDirection,
            food = newFood,
            bonusFood = newBonusFood,
            score = newScore,
            applesEaten = newApplesEaten,
            bonusEaten = newBonusEaten,
            tickIntervalMs = newTickIntervalMs
        )
        currentState = updated
        return StepResult(state = updated, event = event, eventPosition = eventPosition)
    }

    fun createSessionSnapshot(
        elapsedMs: Long,
        initialModeBest: Int,
        isNewRecordLive: Boolean,
        savedAt: Long = System.currentTimeMillis()
    ): SavedGameSession? {
        val state = currentState
        if (state.status != GameStatus.PLAYING && state.status != GameStatus.PAUSED) {
            return null
        }
        val food = state.food ?: return null
        return SavedGameSession(
            gridWidth = gridWidth,
            gridHeight = gridHeight,
            mode = state.mode,
            difficulty = state.difficulty,
            snake = state.snake.toList(),
            direction = state.direction,
            food = food,
            bonusFood = state.bonusFood,
            obstacles = state.obstacles.toSet(),
            score = state.score.coerceAtLeast(0),
            applesEaten = state.applesEaten.coerceAtLeast(0),
            bonusEaten = state.bonusEaten.coerceAtLeast(0),
            tickIntervalMs = state.tickIntervalMs.coerceAtLeast(state.difficulty.minTickMs),
            elapsedMs = elapsedMs.coerceAtLeast(0L),
            initialModeBest = initialModeBest.coerceAtLeast(0),
            isNewRecordLive = isNewRecordLive,
            savedAt = savedAt.coerceAtLeast(0L)
        )
    }

    fun restoreSession(session: SavedGameSession): SnakeGameState? {
        if (session.gridWidth != gridWidth || session.gridHeight != gridHeight) return null
        if (session.snake.size < 3) return null
        if (session.score < 0 || session.applesEaten < 0 || session.bonusEaten < 0 || session.elapsedMs < 0L) {
            return null
        }
        val inBounds: (GridPoint) -> Boolean = { pt ->
            pt.x in 0 until gridWidth && pt.y in 0 until gridHeight
        }
        if (session.snake.any { !inBounds(it) }) return null
        if (session.snake.distinct().size != session.snake.size) return null
        val snakeSet = session.snake.toHashSet()
        if (session.obstacles.any { !inBounds(it) || it in snakeSet }) return null
        if (!inBounds(session.food) || session.food in snakeSet || session.food in session.obstacles) {
            return null
        }
        val bonus = session.bonusFood
        if (bonus != null) {
            if (!inBounds(bonus.position) ||
                bonus.position in snakeSet ||
                bonus.position in session.obstacles ||
                bonus.position == session.food ||
                bonus.remainingTicks <= 0 ||
                bonus.maxTicks <= 0
            ) {
                return null
            }
        }

        val restored = SnakeGameState(
            gridWidth = gridWidth,
            gridHeight = gridHeight,
            snake = session.snake.toList(),
            previousSnake = session.snake.toList(),
            direction = session.direction,
            food = session.food,
            bonusFood = bonus,
            obstacles = session.obstacles.toSet(),
            score = session.score,
            applesEaten = session.applesEaten,
            bonusEaten = session.bonusEaten,
            tickIntervalMs = session.tickIntervalMs.coerceAtLeast(session.difficulty.minTickMs),
            mode = session.mode,
            difficulty = session.difficulty,
            status = GameStatus.PAUSED,
            endReason = GameEndReason.NONE
        )
        pendingDirections.clear()
        currentState = restored
        return restored
    }

    internal fun loadStateForTest(state: SnakeGameState) {
        pendingDirections.clear()
        currentState = state
    }

    internal fun calculateTickIntervalMs(difficulty: Difficulty, applesEaten: Int): Long {
        val speedUps = applesEaten / SPEED_UP_EVERY_APPLES
        return maxOf(
            difficulty.minTickMs,
            difficulty.baseTickMs - speedUps * difficulty.speedStepMs
        )
    }

    private fun createInitialState(mode: GameMode, difficulty: Difficulty): SnakeGameState {
        val midY = gridHeight / 2
        val headX = gridWidth / 2 - 1
        val initialSnake = listOf(
            GridPoint(headX, midY),
            GridPoint(headX - 1, midY),
            GridPoint(headX - 2, midY)
        )
        val obstacles = if (mode == GameMode.OBSTACLES) {
            buildObstacles(midY)
        } else {
            emptySet()
        }
        val freeCells = findFreeCells(initialSnake, obstacles)
        val food = if (freeCells.isNotEmpty()) {
            freeCells[random.nextInt(freeCells.size)]
        } else {
            null
        }
        return SnakeGameState(
            gridWidth = gridWidth,
            gridHeight = gridHeight,
            snake = initialSnake,
            previousSnake = initialSnake,
            direction = Direction.RIGHT,
            food = food,
            bonusFood = null,
            obstacles = obstacles,
            score = 0,
            applesEaten = 0,
            bonusEaten = 0,
            tickIntervalMs = difficulty.baseTickMs,
            mode = mode,
            difficulty = difficulty,
            status = GameStatus.READY,
            endReason = GameEndReason.NONE
        )
    }

    private fun buildObstacles(spawnRow: Int): Set<GridPoint> {
        val candidates = listOf(
            // Top-left L
            GridPoint(3, 3), GridPoint(4, 3), GridPoint(3, 4),
            // Top-right L
            GridPoint(14, 3), GridPoint(13, 3), GridPoint(14, 4),
            // Bottom-left L
            GridPoint(3, 14), GridPoint(4, 14), GridPoint(3, 13),
            // Bottom-right L
            GridPoint(14, 14), GridPoint(13, 14), GridPoint(14, 13),
            // Symmetric inner horizontal bars well clear of spawn row 9
            GridPoint(8, 5), GridPoint(9, 5),
            GridPoint(8, 12), GridPoint(9, 12)
        )
        return candidates.filterTo(linkedSetOf()) { pt ->
            pt.x in 0 until gridWidth &&
                pt.y in 0 until gridHeight &&
                pt.y != spawnRow
        }
    }

    private fun findFreeCells(
        snake: List<GridPoint>,
        obstacles: Set<GridPoint>
    ): List<GridPoint> {
        val occupied = HashSet<GridPoint>(snake.size + obstacles.size)
        occupied.addAll(snake)
        occupied.addAll(obstacles)
        val free = ArrayList<GridPoint>(gridWidth * gridHeight - occupied.size)
        for (y in 0 until gridHeight) {
            for (x in 0 until gridWidth) {
                val pt = GridPoint(x, y)
                if (pt !in occupied) {
                    free.add(pt)
                }
            }
        }
        return free
    }

    companion object {
        const val DEFAULT_GRID_SIZE = 18
        const val MAX_PENDING_DIRECTIONS = 2
        const val NORMAL_FOOD_POINTS = 10
        const val BONUS_FOOD_POINTS = 30
        const val BONUS_SPAWN_EVERY_APPLES = 5
        const val BONUS_LIFETIME_TICKS = 36
        const val SPEED_UP_EVERY_APPLES = 5
    }
}
