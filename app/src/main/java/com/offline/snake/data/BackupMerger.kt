package com.offline.snake.data

import com.offline.snake.model.BackupSnapshot
import com.offline.snake.model.GameEndReason
import com.offline.snake.model.RestoreStrategy

object BackupMerger {

    fun apply(
        local: BackupSnapshot,
        incoming: BackupSnapshot,
        strategy: RestoreStrategy,
        restoreSettings: Boolean
    ): BackupSnapshot {
        val targetSettings = if (restoreSettings) incoming.settings else local.settings

        if (strategy == RestoreStrategy.OVERWRITE) {
            val normalizedHistory = incoming.history
                .sortedWith(compareByDescending { it.playedAt })
                .distinctBy { it.id }
                .take(BackupSnapshot.MAX_HISTORY_RECORDS)
            val modeBests = incoming.stats.modeBests.mapValues { it.value.coerceAtLeast(0) }
            val overallBest = maxOf(
                incoming.stats.overallBest.coerceAtLeast(0),
                modeBests.values.maxOrNull() ?: 0
            )
            val currentModeKey = BackupCodec.modeBestKey(targetSettings.mode, targetSettings.difficulty)
            val sanitizedStats = incoming.stats.copy(
                currentModeBest = modeBests[currentModeKey] ?: 0,
                overallBest = overallBest,
                totalGames = incoming.stats.totalGames.coerceAtLeast(normalizedHistory.size),
                totalApplesEaten = incoming.stats.totalApplesEaten.coerceAtLeast(0),
                totalBonusEaten = incoming.stats.totalBonusEaten.coerceAtLeast(0),
                totalVictories = incoming.stats.totalVictories.coerceAtLeast(0),
                bestLength = maxOf(
                    incoming.stats.bestLength.coerceAtLeast(3),
                    normalizedHistory.maxOfOrNull { it.length } ?: 3
                ),
                modeBests = modeBests
            )
            return BackupSnapshot(
                schemaVersion = BackupSnapshot.CURRENT_SCHEMA_VERSION,
                exportedAt = maxOf(local.exportedAt, incoming.exportedAt),
                stats = sanitizedStats,
                settings = targetSettings,
                history = normalizedHistory,
                savedGame = incoming.savedGame
            )
        }

        // MERGE strategy: union mode bests by max, deduplicate history by ID, stay 100% idempotent
        val mergedModeBests = linkedMapOf<String, Int>()
        val allKeys = (local.stats.modeBests.keys + incoming.stats.modeBests.keys).sorted()
        for (key in allKeys) {
            val localVal = local.stats.modeBests[key] ?: 0
            val incomingVal = incoming.stats.modeBests[key] ?: 0
            mergedModeBests[key] = maxOf(localVal, incomingVal).coerceAtLeast(0)
        }

        val localIds = local.history.mapTo(HashSet(local.history.size)) { it.id }
        val novelIncoming = incoming.history
            .distinctBy { it.id }
            .filter { it.id !in localIds }

        val mergedHistory = (local.history + novelIncoming)
            .sortedWith(compareByDescending { it.playedAt })
            .distinctBy { it.id }
            .take(BackupSnapshot.MAX_HISTORY_RECORDS)

        val totalGames = maxOf(
            local.stats.totalGames + novelIncoming.size,
            incoming.stats.totalGames,
            mergedHistory.size
        )
        val totalApplesEaten = maxOf(
            local.stats.totalApplesEaten + novelIncoming.sumOf { it.applesEaten.coerceAtLeast(0) },
            incoming.stats.totalApplesEaten
        )
        val totalBonusEaten = maxOf(
            local.stats.totalBonusEaten + novelIncoming.sumOf { it.bonusEaten.coerceAtLeast(0) },
            incoming.stats.totalBonusEaten
        )
        val totalVictories = maxOf(
            local.stats.totalVictories + novelIncoming.count { it.endReason == GameEndReason.BOARD_FULL },
            incoming.stats.totalVictories
        )
        val bestLength = maxOf(
            local.stats.bestLength.coerceAtLeast(3),
            incoming.stats.bestLength.coerceAtLeast(3),
            mergedHistory.maxOfOrNull { it.length } ?: 3
        )
        val overallBest = maxOf(
            local.stats.overallBest.coerceAtLeast(0),
            incoming.stats.overallBest.coerceAtLeast(0),
            mergedModeBests.values.maxOrNull() ?: 0
        )
        val currentModeKey = BackupCodec.modeBestKey(targetSettings.mode, targetSettings.difficulty)

        val mergedSavedGame = when {
            local.savedGame == null -> incoming.savedGame
            incoming.savedGame == null -> local.savedGame
            incoming.savedGame.savedAt >= local.savedGame.savedAt -> incoming.savedGame
            else -> local.savedGame
        }

        return BackupSnapshot(
            schemaVersion = BackupSnapshot.CURRENT_SCHEMA_VERSION,
            exportedAt = maxOf(local.exportedAt, incoming.exportedAt),
            stats = local.stats.copy(
                currentModeBest = mergedModeBests[currentModeKey] ?: 0,
                overallBest = overallBest,
                totalGames = totalGames,
                totalApplesEaten = totalApplesEaten,
                totalBonusEaten = totalBonusEaten,
                totalVictories = totalVictories,
                bestLength = bestLength,
                modeBests = mergedModeBests
            ),
            settings = targetSettings,
            history = mergedHistory,
            savedGame = mergedSavedGame
        )
    }
}
