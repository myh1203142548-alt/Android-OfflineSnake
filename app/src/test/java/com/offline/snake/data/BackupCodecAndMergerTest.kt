package com.offline.snake.data

import com.offline.snake.model.BackupDecodeResult
import com.offline.snake.model.BackupSnapshot
import com.offline.snake.model.BonusFood
import com.offline.snake.model.Difficulty
import com.offline.snake.model.Direction
import com.offline.snake.model.GameEndReason
import com.offline.snake.model.GameMode
import com.offline.snake.model.GameSettings
import com.offline.snake.model.GameTheme
import com.offline.snake.model.GridPoint
import com.offline.snake.model.HighScoreStats
import com.offline.snake.model.MatchRecord
import com.offline.snake.model.RestoreStrategy
import com.offline.snake.model.SavedGameSession
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCodecAndMergerTest {

    private fun sampleSnapshot(
        exportedAt: Long = 1766300000000L,
        theme: GameTheme = GameTheme.RETRO_LCD,
        history: List<MatchRecord> = listOf(
            MatchRecord(
                id = "m-2",
                playedAt = 1766300000000L,
                mode = GameMode.OBSTACLES,
                difficulty = Difficulty.FAST,
                score = 210,
                length = 21,
                applesEaten = 15,
                bonusEaten = 2,
                durationSec = 92,
                endReason = GameEndReason.HIT_OBSTACLE,
                isNewRecord = true
            ),
            MatchRecord(
                id = "m-1",
                playedAt = 1766290000000L,
                mode = GameMode.CLASSIC,
                difficulty = Difficulty.NORMAL,
                score = 80,
                length = 11,
                applesEaten = 8,
                bonusEaten = 0,
                durationSec = 40,
                endReason = GameEndReason.HIT_WALL,
                isNewRecord = false
            )
        )
    ): BackupSnapshot {
        val modeBests = linkedMapOf(
            BackupCodec.modeBestKey(GameMode.CLASSIC, Difficulty.SLOW) to 50,
            BackupCodec.modeBestKey(GameMode.CLASSIC, Difficulty.NORMAL) to 120,
            BackupCodec.modeBestKey(GameMode.CLASSIC, Difficulty.FAST) to 140,
            BackupCodec.modeBestKey(GameMode.WRAP, Difficulty.SLOW) to 70,
            BackupCodec.modeBestKey(GameMode.WRAP, Difficulty.NORMAL) to 160,
            BackupCodec.modeBestKey(GameMode.WRAP, Difficulty.FAST) to 180,
            BackupCodec.modeBestKey(GameMode.OBSTACLES, Difficulty.SLOW) to 60,
            BackupCodec.modeBestKey(GameMode.OBSTACLES, Difficulty.NORMAL) to 130,
            BackupCodec.modeBestKey(GameMode.OBSTACLES, Difficulty.FAST) to 210
        )
        return BackupSnapshot(
            schemaVersion = BackupSnapshot.CURRENT_SCHEMA_VERSION,
            exportedAt = exportedAt,
            stats = HighScoreStats(
                currentModeBest = 120,
                overallBest = 210,
                totalGames = 24,
                totalApplesEaten = 185,
                totalBonusEaten = 9,
                totalVictories = 1,
                bestLength = 21,
                modeBests = modeBests
            ),
            settings = GameSettings(
                mode = GameMode.OBSTACLES,
                difficulty = Difficulty.FAST,
                theme = theme,
                showDPad = false,
                soundEnabled = true,
                hapticsEnabled = false,
                autoBackupEnabled = true
            ),
            history = history
        )
    }

    @Test
    fun jsonEncodeDecodeRoundTripPreservesAllData() {
        val original = sampleSnapshot()
        val encoded = BackupCodec.encodeJson(original)
        val decoded = BackupCodec.decodeJson(encoded)

        assertTrue("Expected Success, got $decoded", decoded is BackupDecodeResult.Success)
        val restored = (decoded as BackupDecodeResult.Success).snapshot
        assertEquals(original.exportedAt, restored.exportedAt)
        assertEquals(original.stats.overallBest, restored.stats.overallBest)
        assertEquals(original.stats.totalGames, restored.stats.totalGames)
        assertEquals(original.stats.totalApplesEaten, restored.stats.totalApplesEaten)
        assertEquals(original.stats.totalBonusEaten, restored.stats.totalBonusEaten)
        assertEquals(original.stats.totalVictories, restored.stats.totalVictories)
        assertEquals(original.stats.bestLength, restored.stats.bestLength)
        assertEquals(original.stats.modeBests, restored.stats.modeBests)
        assertEquals(original.settings, restored.settings)
        assertEquals(original.history, restored.history)
    }

    @Test
    fun checksumRejectsTamperedScore() {
        val encoded = BackupCodec.encodeJson(sampleSnapshot())
        val tampered = encoded.replace("\"overallBest\":210", "\"overallBest\":9999")
        val decoded = BackupCodec.decodeJson(tampered)
        assertTrue(decoded is BackupDecodeResult.Error)
        assertTrue((decoded as BackupDecodeResult.Error).message.contains("校验失败"))
    }

    @Test
    fun whitespaceReformattedValidJsonStillPassesChecksum() {
        val encoded = BackupCodec.encodeJson(sampleSnapshot())
        val spaced = encoded
            .replace("{", "{\n  ")
            .replace("}", "\n}")
            .replace(",", ",\n  ")
            .replace(":", " : ")
        val decoded = BackupCodec.decodeJson(spaced)
        assertTrue("Expected reformatted valid JSON to pass, got $decoded", decoded is BackupDecodeResult.Success)
    }

    @Test
    fun invalidJsonWrongAppIdAndUnsupportedVersionReturnErrors() {
        assertTrue(BackupCodec.decodeJson("not json").let { it is BackupDecodeResult.Error })
        assertTrue(BackupCodec.decodeJson("").let { it is BackupDecodeResult.Error })

        val valid = BackupCodec.encodeJson(sampleSnapshot())
        val wrongApp = valid.replace("\"com.offline.snake\"", "\"com.other.game\"")
        assertTrue(BackupCodec.decodeJson(wrongApp) is BackupDecodeResult.Error)

        val futureVer = valid.replace("\"schemaVersion\":1", "\"schemaVersion\":99")
        assertTrue(BackupCodec.decodeJson(futureVer) is BackupDecodeResult.Error)
    }

    @Test
    fun migrationCodeRoundTripHandlesWhitespaceAndLineBreaks() {
        val original = sampleSnapshot()
        val code = BackupCodec.encodeMigrationCode(original)
        assertTrue(code.startsWith(BackupCodec.MIGRATION_PREFIX))

        // Simulate chat app wrapping lines and adding spaces
        val wrapped = code.chunked(24).joinToString("\n  ")
        val decoded = BackupCodec.decodeMigrationCode("  $wrapped \r\n ")
        assertTrue("Expected Success, got $decoded", decoded is BackupDecodeResult.Success)
        val restored = (decoded as BackupDecodeResult.Success).snapshot
        assertEquals(original.stats.overallBest, restored.stats.overallBest)
        assertEquals(original.stats.modeBests, restored.stats.modeBests)
        assertEquals(original.history, restored.history)
        assertEquals(original.settings, restored.settings)
    }

    @Test
    fun parseAnyBackupDetectsBothCodeAndJson() {
        val snap = sampleSnapshot()
        val asJson = BackupCodec.encodeJson(snap)
        val asCode = BackupCodec.encodeMigrationCode(snap)

        assertTrue(BackupCodec.parseAnyBackup(asJson) is BackupDecodeResult.Success)
        assertTrue(BackupCodec.parseAnyBackup(asCode) is BackupDecodeResult.Success)
        assertTrue(BackupCodec.parseAnyBackup("hello world") is BackupDecodeResult.Error)
    }

    @Test
    fun mergeCombinesDisjointHistoriesFromTwoDevices() {
        val phoneA = BackupSnapshot(
            exportedAt = 1000L,
            stats = HighScoreStats(
                currentModeBest = 100,
                overallBest = 100,
                totalGames = 2,
                totalApplesEaten = 15,
                totalBonusEaten = 1,
                totalVictories = 0,
                bestLength = 12,
                modeBests = mapOf("CLASSIC_NORMAL" to 100)
            ),
            settings = GameSettings(mode = GameMode.CLASSIC, theme = GameTheme.NEON_DARK),
            history = listOf(
                MatchRecord("a1", 1000L, GameMode.CLASSIC, Difficulty.NORMAL, 100, 12, 10, 0, 50, GameEndReason.HIT_WALL, true),
                MatchRecord("a2", 900L, GameMode.CLASSIC, Difficulty.NORMAL, 50, 8, 5, 1, 25, GameEndReason.HIT_SELF, false)
            )
        )
        val phoneB = BackupSnapshot(
            exportedAt = 2000L,
            stats = HighScoreStats(
                currentModeBest = 150,
                overallBest = 150,
                totalGames = 2,
                totalApplesEaten = 22,
                totalBonusEaten = 2,
                totalVictories = 1,
                bestLength = 16,
                modeBests = mapOf("CLASSIC_NORMAL" to 80, "WRAP_FAST" to 150)
            ),
            settings = GameSettings(mode = GameMode.WRAP, theme = GameTheme.FRESH_LIGHT),
            history = listOf(
                MatchRecord("b1", 2000L, GameMode.WRAP, Difficulty.FAST, 150, 16, 12, 2, 70, GameEndReason.BOARD_FULL, true),
                MatchRecord("b2", 1500L, GameMode.CLASSIC, Difficulty.NORMAL, 80, 11, 10, 0, 40, GameEndReason.HIT_WALL, false)
            )
        )

        val merged = BackupMerger.apply(phoneA, phoneB, RestoreStrategy.MERGE, restoreSettings = false)
        assertEquals(4, merged.history.size)
        assertEquals(4, merged.stats.totalGames)
        assertEquals(37, merged.stats.totalApplesEaten)
        assertEquals(3, merged.stats.totalBonusEaten)
        assertEquals(1, merged.stats.totalVictories)
        assertEquals(16, merged.stats.bestLength)
        assertEquals(150, merged.stats.overallBest)
        assertEquals(100, merged.stats.modeBests["CLASSIC_NORMAL"])
        assertEquals(150, merged.stats.modeBests["WRAP_FAST"])
        assertEquals(GameTheme.NEON_DARK, merged.settings.theme)
    }

    @Test
    fun mergeIsIdempotentWhenReImportingSameBackup() {
        val snap = sampleSnapshot()
        val first = BackupMerger.apply(snap, snap, RestoreStrategy.MERGE, restoreSettings = true)
        val second = BackupMerger.apply(first, snap, RestoreStrategy.MERGE, restoreSettings = true)

        assertEquals(snap.stats.totalGames, first.stats.totalGames)
        assertEquals(snap.stats.totalGames, second.stats.totalGames)
        assertEquals(snap.stats.totalApplesEaten, second.stats.totalApplesEaten)
        assertEquals(snap.stats.totalBonusEaten, second.stats.totalBonusEaten)
        assertEquals(snap.stats.totalVictories, second.stats.totalVictories)
        assertEquals(snap.history, second.history)
    }

    @Test
    fun mergePreservesOverFiftyLifetimeGamesOnFreshInstall() {
        val emptyLocal = BackupSnapshot(
            exportedAt = 0L,
            stats = HighScoreStats(),
            settings = GameSettings(),
            history = emptyList()
        )
        val bigIncoming = BackupSnapshot(
            exportedAt = 5000L,
            stats = HighScoreStats(
                overallBest = 320,
                totalGames = 128,
                totalApplesEaten = 950,
                totalBonusEaten = 40,
                totalVictories = 3,
                bestLength = 35,
                modeBests = mapOf("CLASSIC_NORMAL" to 320)
            ),
            settings = GameSettings(theme = GameTheme.FRESH_LIGHT),
            history = (1..50).map { i ->
                MatchRecord("id-$i", i * 1000L, GameMode.CLASSIC, Difficulty.NORMAL, i * 2, 5, 2, 0, 15, GameEndReason.HIT_WALL, false)
            }
        )

        val restored = BackupMerger.apply(emptyLocal, bigIncoming, RestoreStrategy.MERGE, restoreSettings = true)
        assertEquals(128, restored.stats.totalGames)
        assertEquals(950, restored.stats.totalApplesEaten)
        assertEquals(40, restored.stats.totalBonusEaten)
        assertEquals(3, restored.stats.totalVictories)
        assertEquals(50, restored.history.size)
        assertEquals(GameTheme.FRESH_LIGHT, restored.settings.theme)
    }

    @Test
    fun overwriteReplacesDataAndRespectsRestoreSettingsFlag() {
        val local = sampleSnapshot(theme = GameTheme.NEON_DARK)
        val incoming = BackupSnapshot(
            exportedAt = 9999L,
            stats = HighScoreStats(
                overallBest = 40,
                totalGames = 1,
                totalApplesEaten = 4,
                modeBests = mapOf("WRAP_SLOW" to 40)
            ),
            settings = GameSettings(mode = GameMode.WRAP, difficulty = Difficulty.SLOW, theme = GameTheme.FRESH_LIGHT),
            history = listOf(
                MatchRecord("only", 9999L, GameMode.WRAP, Difficulty.SLOW, 40, 7, 4, 0, 20, GameEndReason.HIT_SELF, true)
            )
        )

        val keepLocalSettings = BackupMerger.apply(local, incoming, RestoreStrategy.OVERWRITE, restoreSettings = false)
        assertEquals(1, keepLocalSettings.stats.totalGames)
        assertEquals(40, keepLocalSettings.stats.overallBest)
        assertEquals(1, keepLocalSettings.history.size)
        assertEquals(GameTheme.NEON_DARK, keepLocalSettings.settings.theme)

        val applyIncomingSettings = BackupMerger.apply(local, incoming, RestoreStrategy.OVERWRITE, restoreSettings = true)
        assertEquals(GameTheme.FRESH_LIGHT, applyIncomingSettings.settings.theme)
        assertEquals(GameMode.WRAP, applyIncomingSettings.settings.mode)
    }

    private fun sampleSavedGame(savedAt: Long = 1766305000000L, score: Int = 90): SavedGameSession =
        SavedGameSession(
            gridWidth = 18,
            gridHeight = 18,
            mode = GameMode.OBSTACLES,
            difficulty = Difficulty.FAST,
            snake = listOf(GridPoint(8, 9), GridPoint(7, 9), GridPoint(6, 9), GridPoint(5, 9)),
            direction = Direction.UP,
            food = GridPoint(12, 6),
            bonusFood = BonusFood(GridPoint(2, 10), remainingTicks = 22, maxTicks = 36),
            obstacles = linkedSetOf(GridPoint(3, 3), GridPoint(4, 3), GridPoint(8, 5)),
            score = score,
            applesEaten = 6,
            bonusEaten = 1,
            tickIntervalMs = 83L,
            elapsedMs = 19400L,
            initialModeBest = 70,
            isNewRecordLive = true,
            savedAt = savedAt
        )

    @Test
    fun savedGameStandaloneJsonRoundTrip() {
        val original = sampleSavedGame()
        val encoded = BackupCodec.encodeSavedGameJson(original)
        val decoded = BackupCodec.decodeSavedGameJson(encoded)
        assertEquals(original, decoded)
        assertNull(BackupCodec.decodeSavedGameJson("corrupted"))
    }

    @Test
    fun backupWithSavedGameJsonAndMigrationCodeRoundTrip() {
        val saved = sampleSavedGame()
        val original = sampleSnapshot().copy(savedGame = saved)

        val json = BackupCodec.encodeJson(original)
        assertTrue(json.contains("\"savedGame\""))
        val decodedJson = BackupCodec.decodeJson(json)
        assertTrue("Expected Success, got $decodedJson", decodedJson is BackupDecodeResult.Success)
        assertEquals(saved, (decodedJson as BackupDecodeResult.Success).snapshot.savedGame)

        val code = BackupCodec.encodeMigrationCode(original)
        val decodedCode = BackupCodec.decodeMigrationCode(code.chunked(28).joinToString("\n"))
        assertTrue("Expected Success, got $decodedCode", decodedCode is BackupDecodeResult.Success)
        assertEquals(saved, (decodedCode as BackupDecodeResult.Success).snapshot.savedGame)
    }

    @Test
    fun checksumRejectsTamperedSavedGame() {
        val original = sampleSnapshot().copy(savedGame = sampleSavedGame(score = 90))
        val encoded = BackupCodec.encodeJson(original)
        val tampered = encoded.replace("\"score\":90", "\"score\":999")
        val decoded = BackupCodec.decodeJson(tampered)
        assertTrue(decoded is BackupDecodeResult.Error)
        assertTrue((decoded as BackupDecodeResult.Error).message.contains("校验失败"))
    }

    @Test
    fun legacyV1BackupWithoutSavedGameStillDecodesAndValidates() {
        val original = sampleSnapshot().copy(savedGame = null)
        val encoded = BackupCodec.encodeJson(original)
        assertFalse("savedGame field must be omitted when null for v1 compatibility", encoded.contains("\"savedGame\""))
        val decoded = BackupCodec.decodeJson(encoded)
        assertTrue(decoded is BackupDecodeResult.Success)
        assertNull((decoded as BackupDecodeResult.Success).snapshot.savedGame)
    }

    @Test
    fun mergeSelectsNewerSavedGameAndOverwriteReplacesIt() {
        val older = sampleSavedGame(savedAt = 1000L, score = 50)
        val newer = sampleSavedGame(savedAt = 2000L, score = 110)

        val local = sampleSnapshot().copy(savedGame = older)
        val incoming = sampleSnapshot().copy(savedGame = newer)
        val merged = BackupMerger.apply(local, incoming, RestoreStrategy.MERGE, restoreSettings = false)
        assertEquals(newer, merged.savedGame)

        val incomingOlder = sampleSnapshot().copy(savedGame = older)
        val localNewer = sampleSnapshot().copy(savedGame = newer)
        val mergedKeepLocal = BackupMerger.apply(localNewer, incomingOlder, RestoreStrategy.MERGE, restoreSettings = false)
        assertEquals(newer, mergedKeepLocal.savedGame)

        val incomingNone = sampleSnapshot().copy(savedGame = null)
        val mergedPreserveLocal = BackupMerger.apply(localNewer, incomingNone, RestoreStrategy.MERGE, restoreSettings = false)
        assertNotNull(mergedPreserveLocal.savedGame)
        assertEquals(newer, mergedPreserveLocal.savedGame)

        val overwritten = BackupMerger.apply(localNewer, incomingNone, RestoreStrategy.OVERWRITE, restoreSettings = false)
        assertNull(overwritten.savedGame)
    }
}
