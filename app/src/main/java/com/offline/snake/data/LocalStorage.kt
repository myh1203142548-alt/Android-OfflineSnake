package com.offline.snake.data

import android.content.Context
import android.content.SharedPreferences
import com.offline.snake.model.BackupSnapshot
import com.offline.snake.model.Difficulty
import com.offline.snake.model.GameEndReason
import com.offline.snake.model.GameMode
import com.offline.snake.model.GameSettings
import com.offline.snake.model.GameTheme
import com.offline.snake.model.HighScoreStats
import com.offline.snake.model.MatchRecord
import com.offline.snake.model.RestoreStrategy
import com.offline.snake.model.SavedGameSession

class LocalStorage(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadSettings(): GameSettings {
        val mode = parseEnum(prefs.getString(KEY_MODE, null), GameMode.CLASSIC)
        val difficulty = parseEnum(prefs.getString(KEY_DIFFICULTY, null), Difficulty.NORMAL)
        val theme = parseEnum(prefs.getString(KEY_THEME, null), GameTheme.NEON_DARK)
        val showDPad = prefs.getBoolean(KEY_SHOW_DPAD, true)
        val soundEnabled = prefs.getBoolean(KEY_SOUND_ENABLED, true)
        val hapticsEnabled = prefs.getBoolean(KEY_HAPTICS_ENABLED, true)
        val autoBackupEnabled = prefs.getBoolean(KEY_AUTO_BACKUP_ENABLED, true)
        return GameSettings(
            mode = mode,
            difficulty = difficulty,
            theme = theme,
            showDPad = showDPad,
            soundEnabled = soundEnabled,
            hapticsEnabled = hapticsEnabled,
            autoBackupEnabled = autoBackupEnabled
        )
    }

    fun saveSettings(settings: GameSettings) {
        prefs.edit()
            .putString(KEY_MODE, settings.mode.name)
            .putString(KEY_DIFFICULTY, settings.difficulty.name)
            .putString(KEY_THEME, settings.theme.name)
            .putBoolean(KEY_SHOW_DPAD, settings.showDPad)
            .putBoolean(KEY_SOUND_ENABLED, settings.soundEnabled)
            .putBoolean(KEY_HAPTICS_ENABLED, settings.hapticsEnabled)
            .putBoolean(KEY_AUTO_BACKUP_ENABLED, settings.autoBackupEnabled)
            .apply()
    }

    fun getBestScore(mode: GameMode, difficulty: Difficulty): Int =
        prefs.getInt(bestKey(mode, difficulty), 0)

    fun getOverallBest(): Int =
        prefs.getInt(KEY_BEST_OVERALL, 0)

    fun getAllModeBests(): Map<String, Int> {
        val map = linkedMapOf<String, Int>()
        for (mode in GameMode.entries) {
            for (difficulty in Difficulty.entries) {
                val score = prefs.getInt(bestKey(mode, difficulty), 0)
                if (score > 0) {
                    map[BackupCodec.modeBestKey(mode, difficulty)] = score
                }
            }
        }
        return map
    }

    fun getStats(mode: GameMode, difficulty: Difficulty): HighScoreStats {
        val modeBests = getAllModeBests()
        val currentBest = getBestScore(mode, difficulty)
        val overallBest = maxOf(getOverallBest(), modeBests.values.maxOrNull() ?: 0)
        return HighScoreStats(
            currentModeBest = currentBest,
            overallBest = overallBest,
            totalGames = prefs.getInt(KEY_TOTAL_GAMES, 0),
            totalApplesEaten = prefs.getInt(KEY_TOTAL_APPLES, 0),
            totalBonusEaten = prefs.getInt(KEY_TOTAL_BONUS, 0),
            totalVictories = prefs.getInt(KEY_TOTAL_VICTORIES, 0),
            bestLength = prefs.getInt(KEY_BEST_LENGTH, 3).coerceAtLeast(3),
            modeBests = modeBests
        )
    }

    fun loadMatchHistory(): List<MatchRecord> =
        BackupCodec.decodeHistoryJson(prefs.getString(KEY_MATCH_HISTORY, null))

    fun loadSavedGame(): SavedGameSession? =
        BackupCodec.decodeSavedGameJson(prefs.getString(KEY_SAVED_GAME, null))

    fun saveSavedGame(session: SavedGameSession, synchronous: Boolean = false) {
        val editor = prefs.edit()
            .putString(KEY_SAVED_GAME, BackupCodec.encodeSavedGameJson(session))
        if (synchronous) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    fun clearSavedGame(synchronous: Boolean = false) {
        val editor = prefs.edit().remove(KEY_SAVED_GAME)
        if (synchronous) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    fun hasAnyBattleData(): Boolean {
        return prefs.getInt(KEY_TOTAL_GAMES, 0) > 0 ||
            getOverallBest() > 0 ||
            loadMatchHistory().isNotEmpty() ||
            loadSavedGame() != null
    }

    fun updateHighScoreIfNeeded(mode: GameMode, difficulty: Difficulty, score: Int): Boolean {
        val modeKey = bestKey(mode, difficulty)
        val currentModeBest = prefs.getInt(modeKey, 0)
        val currentOverallBest = prefs.getInt(KEY_BEST_OVERALL, 0)
        val beatenMode = score > currentModeBest
        val beatenOverall = score > currentOverallBest
        if (beatenMode || beatenOverall) {
            prefs.edit().apply {
                if (beatenMode) putInt(modeKey, score)
                if (beatenOverall) putInt(KEY_BEST_OVERALL, score)
            }.apply()
        }
        return beatenMode
    }

    fun recordMatchCompleted(record: MatchRecord) {
        val modeKey = bestKey(record.mode, record.difficulty)
        val bestMode = maxOf(prefs.getInt(modeKey, 0), record.score)
        val bestOverall = maxOf(prefs.getInt(KEY_BEST_OVERALL, 0), record.score)
        val totalGames = prefs.getInt(KEY_TOTAL_GAMES, 0) + 1
        val totalApples = prefs.getInt(KEY_TOTAL_APPLES, 0) + record.applesEaten.coerceAtLeast(0)
        val totalBonus = prefs.getInt(KEY_TOTAL_BONUS, 0) + record.bonusEaten.coerceAtLeast(0)
        val totalVictories = prefs.getInt(KEY_TOTAL_VICTORIES, 0) +
            if (record.endReason == GameEndReason.BOARD_FULL) 1 else 0
        val bestLength = maxOf(prefs.getInt(KEY_BEST_LENGTH, 3), record.length.coerceAtLeast(3))

        val updatedHistory = (listOf(record) + loadMatchHistory())
            .distinctBy { it.id }
            .sortedByDescending { it.playedAt }
            .take(BackupSnapshot.MAX_HISTORY_RECORDS)

        prefs.edit()
            .putInt(modeKey, bestMode)
            .putInt(KEY_BEST_OVERALL, bestOverall)
            .putInt(KEY_TOTAL_GAMES, totalGames)
            .putInt(KEY_TOTAL_APPLES, totalApples)
            .putInt(KEY_TOTAL_BONUS, totalBonus)
            .putInt(KEY_TOTAL_VICTORIES, totalVictories)
            .putInt(KEY_BEST_LENGTH, bestLength)
            .putString(KEY_MATCH_HISTORY, BackupCodec.encodeHistoryJson(updatedHistory))
            .apply()
    }

    fun createBackupSnapshot(nowMs: Long = System.currentTimeMillis()): BackupSnapshot {
        val settings = loadSettings()
        val stats = getStats(settings.mode, settings.difficulty)
        val history = loadMatchHistory()
        return BackupSnapshot(
            schemaVersion = BackupSnapshot.CURRENT_SCHEMA_VERSION,
            exportedAt = nowMs,
            stats = stats,
            settings = settings,
            history = history,
            savedGame = loadSavedGame()
        )
    }

    fun applyBackupSnapshot(
        snapshot: BackupSnapshot,
        strategy: RestoreStrategy,
        restoreSettings: Boolean
    ): BackupSnapshot {
        val local = createBackupSnapshot()
        val merged = BackupMerger.apply(
            local = local,
            incoming = snapshot,
            strategy = strategy,
            restoreSettings = restoreSettings
        )
        val editor = prefs.edit()
        for (mode in GameMode.entries) {
            for (difficulty in Difficulty.entries) {
                val codecKey = BackupCodec.modeBestKey(mode, difficulty)
                val value = merged.stats.modeBests[codecKey] ?: 0
                if (value > 0) {
                    editor.putInt(bestKey(mode, difficulty), value)
                } else {
                    editor.remove(bestKey(mode, difficulty))
                }
            }
        }
        editor
            .putInt(KEY_BEST_OVERALL, merged.stats.overallBest)
            .putInt(KEY_TOTAL_GAMES, merged.stats.totalGames)
            .putInt(KEY_TOTAL_APPLES, merged.stats.totalApplesEaten)
            .putInt(KEY_TOTAL_BONUS, merged.stats.totalBonusEaten)
            .putInt(KEY_TOTAL_VICTORIES, merged.stats.totalVictories)
            .putInt(KEY_BEST_LENGTH, merged.stats.bestLength.coerceAtLeast(3))
            .putString(KEY_MATCH_HISTORY, BackupCodec.encodeHistoryJson(merged.history))

        if (merged.savedGame != null) {
            editor.putString(KEY_SAVED_GAME, BackupCodec.encodeSavedGameJson(merged.savedGame))
        } else {
            editor.remove(KEY_SAVED_GAME)
        }

        if (restoreSettings) {
            editor
                .putString(KEY_MODE, merged.settings.mode.name)
                .putString(KEY_DIFFICULTY, merged.settings.difficulty.name)
                .putString(KEY_THEME, merged.settings.theme.name)
                .putBoolean(KEY_SHOW_DPAD, merged.settings.showDPad)
                .putBoolean(KEY_SOUND_ENABLED, merged.settings.soundEnabled)
                .putBoolean(KEY_HAPTICS_ENABLED, merged.settings.hapticsEnabled)
                .putBoolean(KEY_AUTO_BACKUP_ENABLED, merged.settings.autoBackupEnabled)
        }
        editor.commit()
        return merged
    }

    fun getAutoBackupUri(): String? = prefs.getString(KEY_AUTO_BACKUP_URI, null)

    fun getLastAutoBackupAt(): Long = prefs.getLong(KEY_LAST_AUTO_BACKUP_AT, 0L)

    fun saveAutoBackupMeta(uri: String?, timestamp: Long) {
        prefs.edit().apply {
            if (uri != null) {
                putString(KEY_AUTO_BACKUP_URI, uri)
            }
            putLong(KEY_LAST_AUTO_BACKUP_AT, timestamp)
        }.apply()
    }

    fun resetStats() {
        val editor = prefs.edit()
        for (mode in GameMode.entries) {
            for (difficulty in Difficulty.entries) {
                editor.remove(bestKey(mode, difficulty))
            }
        }
        editor
            .remove(KEY_BEST_OVERALL)
            .remove(KEY_TOTAL_GAMES)
            .remove(KEY_TOTAL_APPLES)
            .remove(KEY_TOTAL_BONUS)
            .remove(KEY_TOTAL_VICTORIES)
            .remove(KEY_BEST_LENGTH)
            .remove(KEY_MATCH_HISTORY)
            .apply()
    }

    private fun bestKey(mode: GameMode, difficulty: Difficulty): String =
        "best_${mode.name}_${difficulty.name}"

    private inline fun <reified T : Enum<T>> parseEnum(raw: String?, fallback: T): T {
        if (raw.isNullOrBlank()) return fallback
        return runCatching { enumValueOf<T>(raw) }.getOrDefault(fallback)
    }

    companion object {
        private const val PREFS_NAME = "offline_snake_prefs"
        private const val KEY_MODE = "setting_mode"
        private const val KEY_DIFFICULTY = "setting_difficulty"
        private const val KEY_THEME = "setting_theme"
        private const val KEY_SHOW_DPAD = "setting_show_dpad"
        private const val KEY_SOUND_ENABLED = "setting_sound_enabled"
        private const val KEY_HAPTICS_ENABLED = "setting_haptics_enabled"
        private const val KEY_AUTO_BACKUP_ENABLED = "setting_auto_backup_enabled"
        private const val KEY_BEST_OVERALL = "best_overall"
        private const val KEY_TOTAL_GAMES = "total_games"
        private const val KEY_TOTAL_APPLES = "total_apples"
        private const val KEY_TOTAL_BONUS = "total_bonus"
        private const val KEY_TOTAL_VICTORIES = "total_victories"
        private const val KEY_BEST_LENGTH = "best_length"
        private const val KEY_MATCH_HISTORY = "match_history_json"
        private const val KEY_SAVED_GAME = "saved_game_json"
        private const val KEY_AUTO_BACKUP_URI = "auto_backup_uri"
        private const val KEY_LAST_AUTO_BACKUP_AT = "last_auto_backup_at"
    }
}
