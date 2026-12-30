package com.offline.snake.model

enum class RestoreStrategy(val label: String, val description: String) {
    MERGE("智能合并（推荐）", "保留更高纪录，自动去重合并历史对局"),
    OVERWRITE("完全覆盖", "用此存档完全替换当前设备数据")
}

data class BackupSnapshot(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val exportedAt: Long,
    val stats: HighScoreStats,
    val settings: GameSettings,
    val history: List<MatchRecord>,
    val savedGame: SavedGameSession? = null
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
        const val APP_ID = "com.offline.snake"
        const val MAX_HISTORY_RECORDS = 50
    }
}

sealed interface BackupDecodeResult {
    data class Success(val snapshot: BackupSnapshot) : BackupDecodeResult
    data class Error(val message: String) : BackupDecodeResult
}

data class AutoBackupStatus(
    val enabled: Boolean = true,
    val supported: Boolean = true,
    val lastBackupAt: Long = 0L,
    val displayPath: String = DEFAULT_DISPLAY_PATH,
    val lastError: String? = null
) {
    companion object {
        const val DEFAULT_DISPLAY_PATH = "Download/SnakeOffline/snake_auto_backup.json"
    }
}

data class PendingRestorePreview(
    val snapshot: BackupSnapshot,
    val sourceLabel: String
)
