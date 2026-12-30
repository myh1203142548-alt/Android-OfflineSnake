package com.offline.snake.model

data class GridPoint(
    val x: Int,
    val y: Int
)

enum class Direction(val dx: Int, val dy: Int) {
    UP(0, -1),
    DOWN(0, 1),
    LEFT(-1, 0),
    RIGHT(1, 0);

    fun opposite(): Direction = when (this) {
        UP -> DOWN
        DOWN -> UP
        LEFT -> RIGHT
        RIGHT -> LEFT
    }

    fun isOpposite(other: Direction): Boolean = opposite() == other

    fun chineseLabel(): String = when (this) {
        UP -> "向上 ↑"
        DOWN -> "向下 ↓"
        LEFT -> "向左 ←"
        RIGHT -> "向右 →"
    }
}

enum class GameMode(val label: String, val description: String) {
    CLASSIC("经典模式", "撞墙或撞到自身即结束"),
    WRAP("穿墙模式", "边界互通，穿墙从对面出现"),
    OBSTACLES("障碍模式", "含对称障碍墙，极具策略挑战")
}

enum class Difficulty(
    val label: String,
    val baseTickMs: Long,
    val minTickMs: Long,
    val speedStepMs: Long
) {
    SLOW("慢速", 185L, 120L, 5L),
    NORMAL("标准", 135L, 75L, 6L),
    FAST("极速", 95L, 52L, 4L)
}

enum class GameTheme(val label: String) {
    NEON_DARK("霓虹暗夜"),
    RETRO_LCD("复古掌机"),
    FRESH_LIGHT("清新果园")
}

data class BonusFood(
    val position: GridPoint,
    val remainingTicks: Int,
    val maxTicks: Int = 36
)

enum class GameStatus {
    READY,
    PLAYING,
    PAUSED,
    GAME_OVER,
    VICTORY
}

enum class GameEndReason {
    NONE,
    HIT_WALL,
    HIT_SELF,
    HIT_OBSTACLE,
    BOARD_FULL
}

data class GameSettings(
    val mode: GameMode = GameMode.CLASSIC,
    val difficulty: Difficulty = Difficulty.NORMAL,
    val theme: GameTheme = GameTheme.NEON_DARK,
    val showDPad: Boolean = true,
    val soundEnabled: Boolean = true,
    val hapticsEnabled: Boolean = true,
    val autoBackupEnabled: Boolean = true
)

data class MatchRecord(
    val id: String,
    val playedAt: Long,
    val mode: GameMode,
    val difficulty: Difficulty,
    val score: Int,
    val length: Int,
    val applesEaten: Int,
    val bonusEaten: Int,
    val durationSec: Int,
    val endReason: GameEndReason,
    val isNewRecord: Boolean
)

data class HighScoreStats(
    val currentModeBest: Int = 0,
    val overallBest: Int = 0,
    val totalGames: Int = 0,
    val totalApplesEaten: Int = 0,
    val totalBonusEaten: Int = 0,
    val totalVictories: Int = 0,
    val bestLength: Int = 3,
    val modeBests: Map<String, Int> = emptyMap()
)

enum class TickEvent {
    NONE,
    MOVED,
    ATE_FOOD,
    ATE_BONUS,
    GAME_OVER,
    VICTORY
}

data class StepResult(
    val state: SnakeGameState,
    val event: TickEvent,
    val eventPosition: GridPoint? = null
)

data class SnakeGameState(
    val gridWidth: Int = 18,
    val gridHeight: Int = 18,
    val snake: List<GridPoint>,
    val previousSnake: List<GridPoint>,
    val direction: Direction,
    val food: GridPoint?,
    val bonusFood: BonusFood? = null,
    val obstacles: Set<GridPoint> = emptySet(),
    val score: Int = 0,
    val applesEaten: Int = 0,
    val bonusEaten: Int = 0,
    val tickIntervalMs: Long = Difficulty.NORMAL.baseTickMs,
    val mode: GameMode = GameMode.CLASSIC,
    val difficulty: Difficulty = Difficulty.NORMAL,
    val status: GameStatus = GameStatus.READY,
    val endReason: GameEndReason = GameEndReason.NONE
)

data class SavedGameSession(
    val gridWidth: Int = 18,
    val gridHeight: Int = 18,
    val mode: GameMode,
    val difficulty: Difficulty,
    val snake: List<GridPoint>,
    val direction: Direction,
    val food: GridPoint,
    val bonusFood: BonusFood? = null,
    val obstacles: Set<GridPoint> = emptySet(),
    val score: Int = 0,
    val applesEaten: Int = 0,
    val bonusEaten: Int = 0,
    val tickIntervalMs: Long = Difficulty.NORMAL.baseTickMs,
    val elapsedMs: Long = 0L,
    val initialModeBest: Int = 0,
    val isNewRecordLive: Boolean = false,
    val savedAt: Long = 0L
)
