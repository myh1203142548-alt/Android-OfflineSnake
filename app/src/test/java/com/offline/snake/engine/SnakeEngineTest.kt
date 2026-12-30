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
import com.offline.snake.model.TickEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class SnakeEngineTest {

    @Test
    fun initialStateIsValid() {
        val engine = SnakeEngine(random = Random(42))
        val state = engine.reset(GameMode.CLASSIC, Difficulty.NORMAL)

        assertEquals(GameStatus.READY, state.status)
        assertEquals(3, state.snake.size)
        assertEquals(Direction.RIGHT, state.direction)
        assertNotNull(state.food)
        assertFalse(state.food!! in state.snake)
        assertTrue(state.obstacles.isEmpty())
        assertEquals(0, state.score)
        assertEquals(Difficulty.NORMAL.baseTickMs, state.tickIntervalMs)
    }

    @Test
    fun normalMoveAndGrowthOnEatingFood() {
        val engine = SnakeEngine(random = Random(7))
        val base = engine.reset(GameMode.CLASSIC, Difficulty.NORMAL)
        val foodPos = GridPoint(base.snake.first().x + 1, base.snake.first().y)
        engine.loadStateForTest(
            base.copy(
                food = foodPos,
                status = GameStatus.PLAYING
            )
        )

        val result = engine.step()
        assertEquals(TickEvent.ATE_FOOD, result.event)
        assertEquals(foodPos, result.eventPosition)
        assertEquals(10, result.state.score)
        assertEquals(1, result.state.applesEaten)
        assertEquals(4, result.state.snake.size)
        assertEquals(foodPos, result.state.snake.first())
        assertNotNull(result.state.food)
        assertFalse(result.state.food!! in result.state.snake)

        val moveResult = engine.step()
        assertEquals(TickEvent.MOVED, moveResult.event)
        assertEquals(4, moveResult.state.snake.size)
    }

    @Test
    fun twoStepDirectionQueueTurnsSafelyWithoutSelfCollision() {
        val engine = SnakeEngine(random = Random(11))
        val base = engine.reset(GameMode.CLASSIC, Difficulty.NORMAL)
        engine.loadStateForTest(
            base.copy(
                snake = listOf(GridPoint(8, 9), GridPoint(7, 9), GridPoint(6, 9)),
                previousSnake = listOf(GridPoint(8, 9), GridPoint(7, 9), GridPoint(6, 9)),
                direction = Direction.RIGHT,
                food = GridPoint(0, 0),
                status = GameStatus.PLAYING
            )
        )

        // Rapid DOWN then LEFT while heading RIGHT should be buffered and executed across 2 ticks
        assertTrue(engine.enqueueDirection(Direction.DOWN))
        assertTrue(engine.enqueueDirection(Direction.LEFT))
        // Third queued input exceeds buffer capacity 2
        assertFalse(engine.enqueueDirection(Direction.UP))

        val tick1 = engine.step()
        assertEquals(TickEvent.MOVED, tick1.event)
        assertEquals(Direction.DOWN, tick1.state.direction)
        assertEquals(GridPoint(8, 10), tick1.state.snake.first())

        val tick2 = engine.step()
        assertEquals(TickEvent.MOVED, tick2.event)
        assertEquals(Direction.LEFT, tick2.state.direction)
        assertEquals(GridPoint(7, 10), tick2.state.snake.first())
    }

    @Test
    fun reversalDirectionIsRejected() {
        val engine = SnakeEngine(random = Random(1))
        val base = engine.reset(GameMode.CLASSIC, Difficulty.NORMAL)

        // In READY state facing RIGHT, pressing LEFT is ignored and stays READY
        assertFalse(engine.handleDirectionInput(Direction.LEFT))
        assertEquals(GameStatus.READY, engine.currentState.status)

        engine.startIfReady()
        assertFalse(engine.enqueueDirection(Direction.LEFT))
        assertFalse(engine.enqueueDirection(Direction.RIGHT))
        val result = engine.step()
        assertEquals(Direction.RIGHT, result.state.direction)
        assertEquals(GridPoint(base.snake.first().x + 1, base.snake.first().y), result.state.snake.first())
    }

    @Test
    fun classicWallCollisionEndsGame() {
        val engine = SnakeEngine(gridWidth = 10, gridHeight = 10, random = Random(2))
        val base = engine.reset(GameMode.CLASSIC, Difficulty.NORMAL)
        engine.loadStateForTest(
            base.copy(
                snake = listOf(GridPoint(9, 5), GridPoint(8, 5), GridPoint(7, 5)),
                previousSnake = listOf(GridPoint(9, 5), GridPoint(8, 5), GridPoint(7, 5)),
                direction = Direction.RIGHT,
                food = GridPoint(0, 0),
                status = GameStatus.PLAYING
            )
        )

        val result = engine.step()
        assertEquals(TickEvent.GAME_OVER, result.event)
        assertEquals(GameStatus.GAME_OVER, result.state.status)
        assertEquals(GameEndReason.HIT_WALL, result.state.endReason)
    }

    @Test
    fun wrapModeWrapsAcrossAllFourEdges() {
        val engine = SnakeEngine(gridWidth = 8, gridHeight = 8, random = Random(3))

        // Right -> Left
        engine.loadStateForTest(
            engine.reset(GameMode.WRAP, Difficulty.NORMAL).copy(
                snake = listOf(GridPoint(7, 3), GridPoint(6, 3), GridPoint(5, 3)),
                previousSnake = listOf(GridPoint(7, 3), GridPoint(6, 3), GridPoint(5, 3)),
                direction = Direction.RIGHT,
                food = GridPoint(4, 4),
                status = GameStatus.PLAYING
            )
        )
        assertEquals(GridPoint(0, 3), engine.step().state.snake.first())

        // Left -> Right
        engine.loadStateForTest(
            engine.currentState.copy(
                snake = listOf(GridPoint(0, 3), GridPoint(1, 3), GridPoint(2, 3)),
                previousSnake = listOf(GridPoint(0, 3), GridPoint(1, 3), GridPoint(2, 3)),
                direction = Direction.LEFT,
                status = GameStatus.PLAYING
            )
        )
        assertEquals(GridPoint(7, 3), engine.step().state.snake.first())

        // Top -> Bottom
        engine.loadStateForTest(
            engine.currentState.copy(
                snake = listOf(GridPoint(3, 0), GridPoint(3, 1), GridPoint(3, 2)),
                previousSnake = listOf(GridPoint(3, 0), GridPoint(3, 1), GridPoint(3, 2)),
                direction = Direction.UP,
                status = GameStatus.PLAYING
            )
        )
        assertEquals(GridPoint(3, 7), engine.step().state.snake.first())

        // Bottom -> Top
        engine.loadStateForTest(
            engine.currentState.copy(
                snake = listOf(GridPoint(3, 7), GridPoint(3, 6), GridPoint(3, 5)),
                previousSnake = listOf(GridPoint(3, 7), GridPoint(3, 6), GridPoint(3, 5)),
                direction = Direction.DOWN,
                status = GameStatus.PLAYING
            )
        )
        assertEquals(GridPoint(3, 0), engine.step().state.snake.first())
    }

    @Test
    fun obstaclesModeCollisionAndFullConnectivity() {
        val engine = SnakeEngine(gridWidth = 18, gridHeight = 18, random = Random(9))
        val initial = engine.reset(GameMode.OBSTACLES, Difficulty.NORMAL)
        assertTrue(initial.obstacles.isNotEmpty())
        assertFalse(initial.food!! in initial.obstacles)

        // Verify spawn segments and 4 cells ahead are unobstructed
        val head = initial.snake.first()
        for (segment in initial.snake) {
            assertFalse("Spawn segment $segment hits obstacle", segment in initial.obstacles)
        }
        for (dx in 1..4) {
            val ahead = GridPoint(head.x + dx, head.y)
            assertFalse("Cell ahead $ahead hits obstacle", ahead in initial.obstacles)
        }

        // BFS confirming all non-obstacle cells form a single connected component
        val allFree = buildSet {
            for (y in 0 until 18) {
                for (x in 0 until 18) {
                    val p = GridPoint(x, y)
                    if (p !in initial.obstacles) add(p)
                }
            }
        }
        val visited = mutableSetOf<GridPoint>()
        val queue = ArrayDeque<GridPoint>()
        queue.addLast(head)
        visited.add(head)
        while (queue.isNotEmpty()) {
            val curr = queue.removeFirst()
            for (dir in Direction.entries) {
                val next = GridPoint(curr.x + dir.dx, curr.y + dir.dy)
                if (next in allFree && visited.add(next)) {
                    queue.addLast(next)
                }
            }
        }
        assertEquals("All free cells must be reachable", allFree.size, visited.size)

        // Moving directly into an obstacle ends the game with HIT_OBSTACLE
        val targetObstacle = initial.obstacles.first()
        val startSnake = listOf(
            GridPoint(targetObstacle.x - 1, targetObstacle.y),
            GridPoint(targetObstacle.x - 2, targetObstacle.y),
            GridPoint(targetObstacle.x - 3, targetObstacle.y)
        )
        engine.loadStateForTest(
            initial.copy(
                snake = startSnake,
                previousSnake = startSnake,
                direction = Direction.RIGHT,
                food = GridPoint(0, 0),
                status = GameStatus.PLAYING
            )
        )
        val hit = engine.step()
        assertEquals(TickEvent.GAME_OVER, hit.event)
        assertEquals(GameEndReason.HIT_OBSTACLE, hit.state.endReason)
    }

    @Test
    fun chasingOwnTailInTightLoopIsLegal() {
        val engine = SnakeEngine(gridWidth = 6, gridHeight = 6, random = Random(5))
        // 4-segment snake arranged in a 2x2 square; head moves right into current tail cell
        val loopSnake = listOf(
            GridPoint(2, 2),
            GridPoint(2, 3),
            GridPoint(3, 3),
            GridPoint(3, 2)
        )
        engine.loadStateForTest(
            engine.reset(GameMode.CLASSIC, Difficulty.NORMAL).copy(
                snake = loopSnake,
                previousSnake = loopSnake,
                direction = Direction.RIGHT,
                food = GridPoint(0, 0),
                status = GameStatus.PLAYING
            )
        )

        val result = engine.step()
        assertEquals(TickEvent.MOVED, result.event)
        assertEquals(GameStatus.PLAYING, result.state.status)
        assertEquals(GridPoint(3, 2), result.state.snake.first())
    }

    @Test
    fun hittingNonTailBodyTriggersSelfCollision() {
        val engine = SnakeEngine(gridWidth = 8, gridHeight = 8, random = Random(6))
        val snake = listOf(
            GridPoint(3, 2),
            GridPoint(2, 2),
            GridPoint(2, 3),
            GridPoint(3, 3),
            GridPoint(4, 3)
        )
        engine.loadStateForTest(
            engine.reset(GameMode.CLASSIC, Difficulty.NORMAL).copy(
                snake = snake,
                previousSnake = snake,
                direction = Direction.DOWN, // collides into (3,3) which is NOT the tail
                food = GridPoint(0, 0),
                status = GameStatus.PLAYING
            )
        )

        val result = engine.step()
        assertEquals(TickEvent.GAME_OVER, result.event)
        assertEquals(GameStatus.GAME_OVER, result.state.status)
        assertEquals(GameEndReason.HIT_SELF, result.state.endReason)
    }

    @Test
    fun bonusFruitSpawnsAwardsPointsAndExpires() {
        val engine = SnakeEngine(gridWidth = 10, gridHeight = 10, random = Random(12))
        val base = engine.reset(GameMode.CLASSIC, Difficulty.NORMAL)
        val foodPos = GridPoint(5, 5)
        engine.loadStateForTest(
            base.copy(
                snake = listOf(GridPoint(4, 5), GridPoint(3, 5), GridPoint(2, 5)),
                previousSnake = listOf(GridPoint(4, 5), GridPoint(3, 5), GridPoint(2, 5)),
                direction = Direction.RIGHT,
                food = foodPos,
                applesEaten = 4,
                score = 40,
                bonusFood = null,
                status = GameStatus.PLAYING
            )
        )

        // Eating 5th apple spawns bonus fruit
        val fifth = engine.step()
        assertEquals(TickEvent.ATE_FOOD, fifth.event)
        assertEquals(5, fifth.state.applesEaten)
        assertEquals(50, fifth.state.score)
        assertNotNull(fifth.state.bonusFood)
        assertEquals(SnakeEngine.BONUS_LIFETIME_TICKS, fifth.state.bonusFood!!.remainingTicks)

        // Eating bonus fruit awards +30
        val bonusPos = GridPoint(6, 5)
        engine.loadStateForTest(
            fifth.state.copy(
                bonusFood = BonusFood(bonusPos, remainingTicks = 10, maxTicks = SnakeEngine.BONUS_LIFETIME_TICKS),
                food = GridPoint(0, 0),
                status = GameStatus.PLAYING
            )
        )
        val ateBonus = engine.step()
        assertEquals(TickEvent.ATE_BONUS, ateBonus.event)
        assertEquals(80, ateBonus.state.score)
        assertEquals(1, ateBonus.state.bonusEaten)
        assertNull(ateBonus.state.bonusFood)

        // Expiry after maxTicks
        engine.loadStateForTest(
            ateBonus.state.copy(
                snake = listOf(GridPoint(2, 1), GridPoint(1, 1), GridPoint(0, 1)),
                previousSnake = listOf(GridPoint(2, 1), GridPoint(1, 1), GridPoint(0, 1)),
                direction = Direction.RIGHT,
                food = GridPoint(9, 9),
                bonusFood = BonusFood(GridPoint(8, 8), remainingTicks = 2, maxTicks = SnakeEngine.BONUS_LIFETIME_TICKS),
                mode = GameMode.WRAP,
                status = GameStatus.PLAYING
            )
        )
        val after1 = engine.step()
        assertEquals(1, after1.state.bonusFood?.remainingTicks)
        val after2 = engine.step()
        assertNull(after2.state.bonusFood)
    }

    @Test
    fun speedScalesAndClampsAtDifficultyMinimum() {
        val engine = SnakeEngine(random = Random(13))
        for (diff in Difficulty.entries) {
            assertEquals(diff.baseTickMs, engine.calculateTickIntervalMs(diff, 0))
            assertTrue(engine.calculateTickIntervalMs(diff, 5) < diff.baseTickMs)
            assertEquals(diff.minTickMs, engine.calculateTickIntervalMs(diff, 500))
        }
    }

    @Test
    fun fillingEntireBoardTriggersVictory() {
        val engine = SnakeEngine(gridWidth = 4, gridHeight = 4, random = Random(14))
        // 15 segments occupying every cell on a 4x4 grid except (3,3), which holds food
        val snake15 = listOf(
            GridPoint(2, 3), GridPoint(1, 3), GridPoint(0, 3),
            GridPoint(0, 2), GridPoint(1, 2), GridPoint(2, 2), GridPoint(3, 2),
            GridPoint(3, 1), GridPoint(2, 1), GridPoint(1, 1), GridPoint(0, 1),
            GridPoint(0, 0), GridPoint(1, 0), GridPoint(2, 0), GridPoint(3, 0)
        )
        assertEquals(15, snake15.size)
        val fullState = SnakeGameState(
            gridWidth = 4,
            gridHeight = 4,
            snake = snake15,
            previousSnake = snake15,
            direction = Direction.RIGHT,
            food = GridPoint(3, 3),
            bonusFood = null,
            obstacles = emptySet(),
            score = 120,
            applesEaten = 12,
            bonusEaten = 0,
            tickIntervalMs = Difficulty.NORMAL.baseTickMs,
            mode = GameMode.CLASSIC,
            difficulty = Difficulty.NORMAL,
            status = GameStatus.PLAYING,
            endReason = GameEndReason.NONE
        )
        engine.loadStateForTest(fullState)

        val result = engine.step()
        assertEquals(TickEvent.VICTORY, result.event)
        assertEquals(GameStatus.VICTORY, result.state.status)
        assertEquals(GameEndReason.BOARD_FULL, result.state.endReason)
        assertEquals(16, result.state.snake.size)
        assertNull(result.state.food)
        assertNull(result.state.bonusFood)
    }

    @Test
    fun createAndRestoreSessionPreservesFullBoardState() {
        val engine = SnakeEngine(random = Random(20))
        val initial = engine.reset(GameMode.OBSTACLES, Difficulty.FAST)
        val snake = listOf(
            GridPoint(8, 9), GridPoint(7, 9), GridPoint(6, 9), GridPoint(5, 9), GridPoint(4, 9)
        )
        val food = GridPoint(9, 9)
        val bonus = BonusFood(GridPoint(11, 8), remainingTicks = 18, maxTicks = 36)
        engine.loadStateForTest(
            initial.copy(
                snake = snake,
                previousSnake = snake,
                direction = Direction.RIGHT,
                food = food,
                bonusFood = bonus,
                score = 60,
                applesEaten = 6,
                bonusEaten = 0,
                tickIntervalMs = 88L,
                status = GameStatus.PLAYING
            )
        )

        val saved = engine.createSessionSnapshot(
            elapsedMs = 14500L,
            initialModeBest = 40,
            isNewRecordLive = true,
            savedAt = 1798000000000L
        )
        assertNotNull(saved)
        assertEquals(GameMode.OBSTACLES, saved!!.mode)
        assertEquals(Difficulty.FAST, saved.difficulty)
        assertEquals(60, saved.score)
        assertEquals(bonus, saved.bonusFood)
        assertEquals(initial.obstacles, saved.obstacles)

        val freshEngine = SnakeEngine(random = Random(21))
        val restored = freshEngine.restoreSession(saved)
        assertNotNull(restored)
        assertEquals(GameStatus.PAUSED, restored!!.status)
        assertEquals(snake, restored.snake)
        assertEquals(food, restored.food)
        assertEquals(bonus, restored.bonusFood)
        assertEquals(initial.obstacles, restored.obstacles)
        assertEquals(60, restored.score)
        assertEquals(88L, restored.tickIntervalMs)

        // Resuming and stepping eats the food right ahead cleanly
        freshEngine.resume()
        val next = freshEngine.step()
        assertEquals(TickEvent.ATE_FOOD, next.event)
        assertEquals(70, next.state.score)
        assertEquals(6, next.state.snake.size)
    }

    @Test
    fun restoreSessionRejectsInvalidSessions() {
        val engine = SnakeEngine(gridWidth = 10, gridHeight = 10, random = Random(22))
        val valid = SavedGameSession(
            gridWidth = 10,
            gridHeight = 10,
            mode = GameMode.CLASSIC,
            difficulty = Difficulty.NORMAL,
            snake = listOf(GridPoint(5, 5), GridPoint(4, 5), GridPoint(3, 5)),
            direction = Direction.RIGHT,
            food = GridPoint(8, 8)
        )
        assertNotNull(engine.restoreSession(valid))

        assertNull(engine.restoreSession(valid.copy(gridWidth = 18)))
        assertNull(engine.restoreSession(valid.copy(snake = listOf(GridPoint(5, 5), GridPoint(4, 5)))))
        assertNull(engine.restoreSession(valid.copy(snake = listOf(GridPoint(10, 5), GridPoint(9, 5), GridPoint(8, 5)))))
        assertNull(engine.restoreSession(valid.copy(snake = listOf(GridPoint(5, 5), GridPoint(4, 5), GridPoint(5, 5)))))
        assertNull(engine.restoreSession(valid.copy(food = GridPoint(5, 5))))
        assertNull(engine.restoreSession(valid.copy(obstacles = setOf(GridPoint(4, 5)))))
        assertNull(engine.restoreSession(valid.copy(obstacles = setOf(GridPoint(8, 8)))))
        assertNull(
            engine.restoreSession(
                valid.copy(bonusFood = BonusFood(GridPoint(8, 8), remainingTicks = 5, maxTicks = 36))
            )
        )
        assertNull(
            engine.restoreSession(
                valid.copy(bonusFood = BonusFood(GridPoint(2, 2), remainingTicks = 0, maxTicks = 36))
            )
        )
    }
}
