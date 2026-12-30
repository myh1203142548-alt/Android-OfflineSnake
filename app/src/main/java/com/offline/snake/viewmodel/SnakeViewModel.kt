package com.offline.snake.viewmodel

import android.app.Application
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.offline.snake.audio.SoundEffect
import com.offline.snake.audio.SoundEngine
import com.offline.snake.data.BackupCodec
import com.offline.snake.data.BackupManager
import com.offline.snake.data.LocalStorage
import com.offline.snake.engine.SnakeEngine
import com.offline.snake.model.AutoBackupStatus
import com.offline.snake.model.BackupDecodeResult
import com.offline.snake.model.Difficulty
import com.offline.snake.model.Direction
import com.offline.snake.model.GameMode
import com.offline.snake.model.GameSettings
import com.offline.snake.model.GameStatus
import com.offline.snake.model.GameTheme
import com.offline.snake.model.GridPoint
import com.offline.snake.model.HighScoreStats
import com.offline.snake.model.MatchRecord
import com.offline.snake.model.PendingRestorePreview
import com.offline.snake.model.RestoreStrategy
import com.offline.snake.model.SavedGameSession
import com.offline.snake.model.SnakeGameState
import com.offline.snake.model.TickEvent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

data class BurstParticle(
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
    val life: Float,
    val maxLife: Float,
    val isBonus: Boolean
)

data class SnakeUiState(
    val gameState: SnakeGameState,
    val settings: GameSettings,
    val stats: HighScoreStats,
    val matchHistory: List<MatchRecord> = emptyList(),
    val savedGame: SavedGameSession? = null,
    val isRestoredSession: Boolean = false,
    val resumeCountdown: Int? = null,
    val tickProgress: Float = 1f,
    val particles: List<BurstParticle> = emptyList(),
    val showSettings: Boolean = false,
    val showBackupSheet: Boolean = false,
    val autoBackupStatus: AutoBackupStatus = AutoBackupStatus(),
    val pendingRestore: PendingRestorePreview? = null,
    val feedbackMessage: String? = null,
    val isNewRecordLive: Boolean = false
)

class SnakeViewModel(application: Application) : AndroidViewModel(application) {

    private val storage = LocalStorage(application)
    private val backupManager = BackupManager(application)
    private val soundEngine = SoundEngine(application)
    private val engine = SnakeEngine()

    private var initialModeBest: Int = 0
    private var gameLoopJob: Job? = null
    private var countdownJob: Job? = null
    private var accumulatorMs: Long = 0L
    private var matchElapsedMs: Long = 0L
    private var lastCheckpointMs: Long = 0L

    private val _uiState: MutableStateFlow<SnakeUiState>
    val uiState: StateFlow<SnakeUiState>

    init {
        val storedSettings = storage.loadSettings()
        val history = storage.loadMatchHistory()
        val saved = storage.loadSavedGame()
        val restoredState = if (saved != null) engine.restoreSession(saved) else null

        if (saved != null && restoredState != null) {
            val effectiveSettings = storedSettings.copy(
                mode = saved.mode,
                difficulty = saved.difficulty
            )
            if (effectiveSettings != storedSettings) {
                storage.saveSettings(effectiveSettings)
            }
            val stats = storage.getStats(saved.mode, saved.difficulty)
            initialModeBest = maxOf(saved.initialModeBest, stats.currentModeBest)
            matchElapsedMs = saved.elapsedMs
            lastCheckpointMs = saved.elapsedMs
            _uiState = MutableStateFlow(
                SnakeUiState(
                    gameState = restoredState,
                    settings = effectiveSettings,
                    stats = stats,
                    matchHistory = history,
                    savedGame = saved,
                    isRestoredSession = true,
                    resumeCountdown = null,
                    tickProgress = 1f,
                    particles = emptyList(),
                    showSettings = false,
                    showBackupSheet = false,
                    autoBackupStatus = buildAutoBackupStatus(effectiveSettings.autoBackupEnabled),
                    pendingRestore = null,
                    feedbackMessage = null,
                    isNewRecordLive = saved.isNewRecordLive
                )
            )
        } else {
            if (saved != null) {
                storage.clearSavedGame()
            }
            val initialState = engine.reset(storedSettings.mode, storedSettings.difficulty)
            val stats = storage.getStats(storedSettings.mode, storedSettings.difficulty)
            initialModeBest = stats.currentModeBest
            _uiState = MutableStateFlow(
                SnakeUiState(
                    gameState = initialState,
                    settings = storedSettings,
                    stats = stats,
                    matchHistory = history,
                    savedGame = null,
                    isRestoredSession = false,
                    resumeCountdown = null,
                    tickProgress = 1f,
                    particles = emptyList(),
                    showSettings = false,
                    showBackupSheet = false,
                    autoBackupStatus = buildAutoBackupStatus(storedSettings.autoBackupEnabled),
                    pendingRestore = null,
                    feedbackMessage = null,
                    isNewRecordLive = false
                )
            )
        }
        uiState = _uiState.asStateFlow()
    }

    fun onDirection(direction: Direction) {
        val current = _uiState.value
        if (current.showSettings || current.showBackupSheet) return
        if (current.resumeCountdown != null) {
            if (engine.enqueueDirection(direction)) {
                soundEngine.play(SoundEffect.TURN, current.settings.soundEnabled)
            }
            return
        }
        val wasReady = current.gameState.status == GameStatus.READY
        val accepted = engine.handleDirectionInput(direction)
        if (!accepted) return

        val updatedState = engine.currentState
        if (wasReady && updatedState.status == GameStatus.PLAYING) {
            accumulatorMs = 0L
            matchElapsedMs = 0L
            lastCheckpointMs = 0L
            storage.clearSavedGame()
            _uiState.update {
                it.copy(
                    gameState = updatedState,
                    savedGame = null,
                    isRestoredSession = false,
                    tickProgress = 0f
                )
            }
            persistCurrentSession(synchronous = false)
            soundEngine.play(SoundEffect.TURN, current.settings.soundEnabled)
            startLoop()
        } else {
            _uiState.update { it.copy(gameState = updatedState) }
            soundEngine.play(SoundEffect.TURN, current.settings.soundEnabled)
        }
    }

    fun startGame() {
        val current = _uiState.value
        when (current.gameState.status) {
            GameStatus.READY -> {
                cancelCountdown()
                accumulatorMs = 0L
                matchElapsedMs = 0L
                lastCheckpointMs = 0L
                storage.clearSavedGame()
                val started = engine.startIfReady()
                _uiState.update {
                    it.copy(
                        gameState = started,
                        savedGame = null,
                        isRestoredSession = false,
                        resumeCountdown = null,
                        tickProgress = 0f,
                        showSettings = false,
                        showBackupSheet = false
                    )
                }
                persistCurrentSession(synchronous = false)
                startLoop()
            }
            GameStatus.PAUSED -> resumeGame()
            GameStatus.GAME_OVER, GameStatus.VICTORY -> restartGame(autoStart = true)
            GameStatus.PLAYING -> Unit
        }
    }

    fun restartGame(autoStart: Boolean = true) {
        cancelCountdown()
        stopLoop()
        accumulatorMs = 0L
        matchElapsedMs = 0L
        lastCheckpointMs = 0L
        storage.clearSavedGame()
        val settings = _uiState.value.settings
        val freshStats = storage.getStats(settings.mode, settings.difficulty)
        initialModeBest = freshStats.currentModeBest
        engine.reset(settings.mode, settings.difficulty)
        val state = if (autoStart) engine.startIfReady() else engine.currentState
        _uiState.update {
            it.copy(
                gameState = state,
                stats = freshStats,
                savedGame = null,
                isRestoredSession = false,
                resumeCountdown = null,
                tickProgress = if (autoStart) 0f else 1f,
                particles = emptyList(),
                showSettings = false,
                showBackupSheet = false,
                isNewRecordLive = false
            )
        }
        if (autoStart) {
            persistCurrentSession(synchronous = false)
            startLoop()
        }
    }

    fun togglePause() {
        val current = _uiState.value
        if (current.resumeCountdown != null) {
            pauseGame()
            return
        }
        when (current.gameState.status) {
            GameStatus.PLAYING -> pauseGame()
            GameStatus.PAUSED -> resumeGame()
            GameStatus.READY -> startGame()
            GameStatus.GAME_OVER, GameStatus.VICTORY -> restartGame(autoStart = true)
        }
    }

    fun pauseGame(isBackground: Boolean = false) {
        cancelCountdown()
        val currentStatus = engine.currentState.status
        if (currentStatus == GameStatus.PLAYING) {
            stopLoop()
            val paused = engine.pause()
            _uiState.update { it.copy(gameState = paused, resumeCountdown = null) }
            persistCurrentSession(synchronous = isBackground)
            if (isBackground &&
                _uiState.value.settings.autoBackupEnabled &&
                backupManager.isAutoBackupSupported() &&
                _uiState.value.savedGame != null
            ) {
                syncAutoBackup(silent = true)
            }
        } else if (isBackground && currentStatus == GameStatus.PAUSED) {
            persistCurrentSession(synchronous = true)
            if (_uiState.value.settings.autoBackupEnabled &&
                backupManager.isAutoBackupSupported() &&
                _uiState.value.savedGame != null
            ) {
                syncAutoBackup(silent = true)
            }
        }
    }

    fun resumeGame() {
        val current = _uiState.value
        if (engine.currentState.status != GameStatus.PAUSED) return
        if (current.showSettings || current.showBackupSheet) return
        if (current.resumeCountdown != null) return

        if (current.isRestoredSession) {
            startResumeCountdown()
        } else {
            val resumed = engine.resume()
            _uiState.update { it.copy(gameState = resumed) }
            startLoop()
        }
    }

    fun resumeSavedGame() {
        val current = _uiState.value
        val saved = current.savedGame ?: storage.loadSavedGame() ?: return
        val restored = engine.restoreSession(saved)
        if (restored == null) {
            storage.clearSavedGame()
            _uiState.update {
                it.copy(
                    savedGame = null,
                    isRestoredSession = false,
                    feedbackMessage = "残局存档已损坏，请开始新对局"
                )
            }
            return
        }
        cancelCountdown()
        stopLoop()
        accumulatorMs = 0L
        matchElapsedMs = saved.elapsedMs
        lastCheckpointMs = saved.elapsedMs
        val updatedSettings = current.settings.copy(
            mode = saved.mode,
            difficulty = saved.difficulty
        )
        if (updatedSettings != current.settings) {
            storage.saveSettings(updatedSettings)
        }
        val stats = storage.getStats(saved.mode, saved.difficulty)
        initialModeBest = maxOf(saved.initialModeBest, stats.currentModeBest)
        _uiState.update {
            it.copy(
                gameState = restored,
                settings = updatedSettings,
                stats = stats,
                savedGame = saved,
                isRestoredSession = true,
                resumeCountdown = null,
                tickProgress = 1f,
                particles = emptyList(),
                showSettings = false,
                showBackupSheet = false,
                isNewRecordLive = saved.isNewRecordLive
            )
        }
        startResumeCountdown()
    }

    fun pauseForBackground() {
        pauseGame(isBackground = true)
    }

    fun openSettings() {
        cancelCountdown()
        if (engine.currentState.status == GameStatus.PLAYING) {
            pauseGame()
        }
        val settings = _uiState.value.settings
        _uiState.update {
            it.copy(
                showSettings = true,
                showBackupSheet = false,
                resumeCountdown = null,
                stats = storage.getStats(settings.mode, settings.difficulty),
                matchHistory = storage.loadMatchHistory()
            )
        }
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettings = false) }
    }

    fun openBackupSheet() {
        cancelCountdown()
        if (engine.currentState.status == GameStatus.PLAYING) {
            pauseGame()
        }
        val settings = _uiState.value.settings
        _uiState.update {
            it.copy(
                showSettings = false,
                showBackupSheet = true,
                resumeCountdown = null,
                stats = storage.getStats(settings.mode, settings.difficulty),
                matchHistory = storage.loadMatchHistory(),
                savedGame = storage.loadSavedGame(),
                autoBackupStatus = buildAutoBackupStatus(settings.autoBackupEnabled)
            )
        }
    }

    fun closeBackupSheet() {
        _uiState.update { it.copy(showBackupSheet = false, pendingRestore = null) }
    }

    fun setMode(mode: GameMode) {
        if (_uiState.value.settings.mode == mode) return
        val updatedSettings = _uiState.value.settings.copy(mode = mode)
        storage.saveSettings(updatedSettings)
        resetForSettingsChange(updatedSettings)
    }

    fun setDifficulty(difficulty: Difficulty) {
        if (_uiState.value.settings.difficulty == difficulty) return
        val updatedSettings = _uiState.value.settings.copy(difficulty = difficulty)
        storage.saveSettings(updatedSettings)
        resetForSettingsChange(updatedSettings)
    }

    fun setTheme(theme: GameTheme) {
        if (_uiState.value.settings.theme == theme) return
        val updatedSettings = _uiState.value.settings.copy(theme = theme)
        storage.saveSettings(updatedSettings)
        _uiState.update { it.copy(settings = updatedSettings) }
    }

    fun setShowDPad(show: Boolean) {
        if (_uiState.value.settings.showDPad == show) return
        val updatedSettings = _uiState.value.settings.copy(showDPad = show)
        storage.saveSettings(updatedSettings)
        _uiState.update { it.copy(settings = updatedSettings) }
    }

    fun setSoundEnabled(enabled: Boolean) {
        if (_uiState.value.settings.soundEnabled == enabled) return
        val updatedSettings = _uiState.value.settings.copy(soundEnabled = enabled)
        storage.saveSettings(updatedSettings)
        _uiState.update { it.copy(settings = updatedSettings) }
        if (enabled) {
            soundEngine.play(SoundEffect.TURN, enabled = true)
        }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        if (_uiState.value.settings.hapticsEnabled == enabled) return
        val updatedSettings = _uiState.value.settings.copy(hapticsEnabled = enabled)
        storage.saveSettings(updatedSettings)
        _uiState.update { it.copy(settings = updatedSettings) }
    }

    fun setAutoBackupEnabled(enabled: Boolean) {
        if (_uiState.value.settings.autoBackupEnabled == enabled) return
        val updatedSettings = _uiState.value.settings.copy(autoBackupEnabled = enabled)
        storage.saveSettings(updatedSettings)
        _uiState.update {
            it.copy(
                settings = updatedSettings,
                autoBackupStatus = buildAutoBackupStatus(enabled)
            )
        }
        if (enabled && backupManager.isAutoBackupSupported() && storage.hasAnyBattleData()) {
            syncAutoBackup(silent = false)
        }
    }

    fun triggerManualAutoBackup() {
        if (!backupManager.isAutoBackupSupported()) {
            _uiState.update {
                it.copy(feedbackMessage = "当前系统低于 Android 10，请使用「导出存档文件」")
            }
            return
        }
        if (engine.currentState.status == GameStatus.PLAYING || engine.currentState.status == GameStatus.PAUSED) {
            persistCurrentSession(synchronous = true)
        }
        if (!storage.hasAnyBattleData()) {
            _uiState.update {
                it.copy(feedbackMessage = "暂无对战数据，完成一局或开始对局后再备份")
            }
            return
        }
        syncAutoBackup(silent = false)
    }

    fun defaultExportFileName(): String = backupManager.defaultExportFileName()

    fun exportBackupToUri(uri: Uri) {
        if (engine.currentState.status == GameStatus.PLAYING || engine.currentState.status == GameStatus.PAUSED) {
            persistCurrentSession(synchronous = true)
        }
        val snapshot = storage.createBackupSnapshot()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                backupManager.exportToUri(uri, snapshot)
            }
            _uiState.update {
                it.copy(
                    feedbackMessage = if (result.isSuccess) {
                        "已导出对战存档文件"
                    } else {
                        "导出失败：${result.exceptionOrNull()?.message ?: "无法写入文件"}"
                    }
                )
            }
        }
    }

    fun prepareShareBackup(onReady: (Uri) -> Unit) {
        if (engine.currentState.status == GameStatus.PLAYING || engine.currentState.status == GameStatus.PAUSED) {
            persistCurrentSession(synchronous = true)
        }
        if (!storage.hasAnyBattleData()) {
            _uiState.update {
                it.copy(feedbackMessage = "暂无对战数据，完成一局或开始对局后再分享")
            }
            return
        }
        val snapshot = storage.createBackupSnapshot()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                backupManager.createShareFileUri(snapshot)
            }
            result.onSuccess { uri ->
                onReady(uri)
            }.onFailure { err ->
                _uiState.update {
                    it.copy(feedbackMessage = "生成分享文件失败：${err.message ?: "未知错误"}")
                }
            }
        }
    }

    fun buildMigrationCode(): String? {
        if (engine.currentState.status == GameStatus.PLAYING || engine.currentState.status == GameStatus.PAUSED) {
            persistCurrentSession(synchronous = true)
        }
        if (!storage.hasAnyBattleData()) {
            _uiState.update {
                it.copy(feedbackMessage = "暂无对战数据，完成一局或开始对局后再生成口令")
            }
            return null
        }
        val snapshot = storage.createBackupSnapshot()
        val code = runCatching { BackupCodec.encodeMigrationCode(snapshot) }.getOrNull()
        if (code == null) {
            _uiState.update { it.copy(feedbackMessage = "生成迁移口令失败") }
        }
        return code
    }

    fun inspectBackupUri(uri: Uri) {
        viewModelScope.launch {
            when (val result = withContext(Dispatchers.IO) { backupManager.importFromUri(uri) }) {
                is BackupDecodeResult.Success -> {
                    _uiState.update {
                        it.copy(
                            pendingRestore = PendingRestorePreview(
                                snapshot = result.snapshot,
                                sourceLabel = "来自存档文件"
                            )
                        )
                    }
                }
                is BackupDecodeResult.Error -> {
                    _uiState.update { it.copy(feedbackMessage = result.message) }
                }
            }
        }
    }

    fun inspectMigrationCode(raw: String) {
        when (val result = BackupCodec.parseAnyBackup(raw)) {
            is BackupDecodeResult.Success -> {
                _uiState.update {
                    it.copy(
                        pendingRestore = PendingRestorePreview(
                            snapshot = result.snapshot,
                            sourceLabel = "来自迁移口令"
                        )
                    )
                }
            }
            is BackupDecodeResult.Error -> {
                _uiState.update { it.copy(feedbackMessage = result.message) }
            }
        }
    }

    fun confirmRestore(strategy: RestoreStrategy, restoreSettings: Boolean) {
        val pending = _uiState.value.pendingRestore ?: return
        val prevSettings = _uiState.value.settings
        cancelCountdown()
        stopLoop()
        storage.applyBackupSnapshot(
            snapshot = pending.snapshot,
            strategy = strategy,
            restoreSettings = restoreSettings
        )
        var updatedSettings = storage.loadSettings()
        val updatedHistory = storage.loadMatchHistory()
        val restoredSaved = storage.loadSavedGame()
        val restoredState = if (restoredSaved != null) engine.restoreSession(restoredSaved) else null

        if (restoredSaved != null && restoredState != null) {
            updatedSettings = updatedSettings.copy(
                mode = restoredSaved.mode,
                difficulty = restoredSaved.difficulty
            )
            storage.saveSettings(updatedSettings)
            val updatedStats = storage.getStats(restoredSaved.mode, restoredSaved.difficulty)
            initialModeBest = maxOf(restoredSaved.initialModeBest, updatedStats.currentModeBest)
            matchElapsedMs = restoredSaved.elapsedMs
            lastCheckpointMs = restoredSaved.elapsedMs
            accumulatorMs = 0L
            _uiState.update {
                it.copy(
                    gameState = restoredState,
                    settings = updatedSettings,
                    stats = updatedStats,
                    matchHistory = updatedHistory,
                    savedGame = restoredSaved,
                    isRestoredSession = true,
                    resumeCountdown = null,
                    tickProgress = 1f,
                    particles = emptyList(),
                    isNewRecordLive = restoredSaved.isNewRecordLive,
                    pendingRestore = null,
                    autoBackupStatus = buildAutoBackupStatus(updatedSettings.autoBackupEnabled),
                    feedbackMessage = "已恢复对战数据与未完残局"
                )
            }
        } else {
            if (restoredSaved != null) {
                storage.clearSavedGame()
            }
            val updatedStats = storage.getStats(updatedSettings.mode, updatedSettings.difficulty)
            initialModeBest = updatedStats.currentModeBest
            val modeOrDiffChanged =
                updatedSettings.mode != prevSettings.mode ||
                    updatedSettings.difficulty != prevSettings.difficulty
            if (modeOrDiffChanged) {
                accumulatorMs = 0L
                matchElapsedMs = 0L
                lastCheckpointMs = 0L
                val resetState = engine.reset(updatedSettings.mode, updatedSettings.difficulty)
                _uiState.update {
                    it.copy(
                        gameState = resetState,
                        settings = updatedSettings,
                        stats = updatedStats,
                        matchHistory = updatedHistory,
                        savedGame = null,
                        isRestoredSession = false,
                        resumeCountdown = null,
                        tickProgress = 1f,
                        particles = emptyList(),
                        isNewRecordLive = false,
                        pendingRestore = null,
                        autoBackupStatus = buildAutoBackupStatus(updatedSettings.autoBackupEnabled),
                        feedbackMessage = "已成功恢复对战数据（${updatedStats.totalGames} 局记录）"
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        settings = updatedSettings,
                        stats = updatedStats,
                        matchHistory = updatedHistory,
                        savedGame = null,
                        isRestoredSession = false,
                        resumeCountdown = null,
                        isNewRecordLive = false,
                        pendingRestore = null,
                        autoBackupStatus = buildAutoBackupStatus(updatedSettings.autoBackupEnabled),
                        feedbackMessage = "已成功恢复对战数据（${updatedStats.totalGames} 局记录）"
                    )
                }
            }
        }

        if (updatedSettings.autoBackupEnabled && backupManager.isAutoBackupSupported() && storage.hasAnyBattleData()) {
            syncAutoBackup(silent = true)
        }
    }

    fun dismissRestorePreview() {
        _uiState.update { it.copy(pendingRestore = null) }
    }

    fun showMessage(message: String) {
        _uiState.update { it.copy(feedbackMessage = message) }
    }

    fun clearFeedbackMessage() {
        _uiState.update { it.copy(feedbackMessage = null) }
    }

    fun resetStats() {
        storage.resetStats()
        val settings = _uiState.value.settings
        val freshStats = storage.getStats(settings.mode, settings.difficulty)
        initialModeBest = 0
        _uiState.update {
            it.copy(
                stats = freshStats,
                matchHistory = emptyList(),
                isNewRecordLive = false,
                feedbackMessage = "已清空本地战绩与历史对局"
            )
        }
    }

    private fun startResumeCountdown() {
        cancelCountdown()
        if (engine.currentState.status != GameStatus.PAUSED) return
        if (_uiState.value.showSettings || _uiState.value.showBackupSheet) return
        countdownJob = viewModelScope.launch {
            for (count in 3 downTo 1) {
                if (!isActive || engine.currentState.status != GameStatus.PAUSED) return@launch
                if (_uiState.value.showSettings || _uiState.value.showBackupSheet) return@launch
                _uiState.update { it.copy(resumeCountdown = count) }
                delay(COUNTDOWN_STEP_MS)
            }
            if (!isActive || engine.currentState.status != GameStatus.PAUSED) return@launch
            if (_uiState.value.showSettings || _uiState.value.showBackupSheet) return@launch
            accumulatorMs = 0L
            val resumed = engine.resume()
            _uiState.update {
                it.copy(
                    gameState = resumed,
                    resumeCountdown = null,
                    isRestoredSession = false,
                    tickProgress = 0f
                )
            }
            countdownJob = null
            startLoop()
        }
    }

    private fun cancelCountdown() {
        countdownJob?.cancel()
        countdownJob = null
    }

    private fun persistCurrentSession(synchronous: Boolean) {
        val snap = engine.createSessionSnapshot(
            elapsedMs = matchElapsedMs,
            initialModeBest = initialModeBest,
            isNewRecordLive = _uiState.value.isNewRecordLive
        ) ?: return
        storage.saveSavedGame(snap, synchronous = synchronous)
        lastCheckpointMs = matchElapsedMs
        _uiState.update { it.copy(savedGame = snap) }
    }

    private fun syncAutoBackup(silent: Boolean) {
        val snapshot = storage.createBackupSnapshot()
        val existingUri = storage.getAutoBackupUri()
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                backupManager.writeAutoBackup(snapshot, existingUri)
            }
            if (result.success) {
                storage.saveAutoBackupMeta(result.uriString, result.timestamp)
            }
            _uiState.update { state ->
                state.copy(
                    autoBackupStatus = buildAutoBackupStatus(
                        enabled = state.settings.autoBackupEnabled,
                        lastError = if (result.success) null else result.errorMessage
                    ),
                    feedbackMessage = when {
                        silent -> state.feedbackMessage
                        result.success -> "已自动备份至下载目录"
                        else -> "自动备份失败：${result.errorMessage ?: "请尝试手动导出"}"
                    }
                )
            }
        }
    }

    private fun buildAutoBackupStatus(
        enabled: Boolean,
        lastError: String? = null
    ): AutoBackupStatus = AutoBackupStatus(
        enabled = enabled,
        supported = backupManager.isAutoBackupSupported(),
        lastBackupAt = storage.getLastAutoBackupAt(),
        displayPath = AutoBackupStatus.DEFAULT_DISPLAY_PATH,
        lastError = lastError
    )

    private fun resetForSettingsChange(updatedSettings: GameSettings) {
        cancelCountdown()
        stopLoop()
        accumulatorMs = 0L
        matchElapsedMs = 0L
        lastCheckpointMs = 0L
        val freshState = engine.reset(updatedSettings.mode, updatedSettings.difficulty)
        val freshStats = storage.getStats(updatedSettings.mode, updatedSettings.difficulty)
        initialModeBest = freshStats.currentModeBest
        // Preserve any existing savedGame so switching mode/difficulty to browse doesn't silently delete it
        val existingSaved = _uiState.value.savedGame ?: storage.loadSavedGame()
        _uiState.update {
            it.copy(
                gameState = freshState,
                settings = updatedSettings,
                stats = freshStats,
                savedGame = existingSaved,
                isRestoredSession = false,
                resumeCountdown = null,
                tickProgress = 1f,
                particles = emptyList(),
                isNewRecordLive = false
            )
        }
    }

    private fun startLoop() {
        if (gameLoopJob?.isActive == true) return
        gameLoopJob = viewModelScope.launch {
            var lastFrameMs = SystemClock.elapsedRealtime()
            while (isActive && engine.currentState.status == GameStatus.PLAYING) {
                delay(FRAME_DELAY_MS)
                val nowMs = SystemClock.elapsedRealtime()
                val rawDeltaMs = (nowMs - lastFrameMs).coerceIn(0L, MAX_FRAME_DELTA_MS)
                lastFrameMs = nowMs

                if (engine.currentState.status != GameStatus.PLAYING) break

                matchElapsedMs += rawDeltaMs
                val deltaSec = rawDeltaMs / 1000f
                var particles = updateParticles(_uiState.value.particles, deltaSec)
                accumulatorMs += rawDeltaMs

                var tickState = engine.currentState
                var tickInterval = tickState.tickIntervalMs.coerceAtLeast(1L)
                var stats = _uiState.value.stats
                var matchHistory = _uiState.value.matchHistory
                var isNewRecordLive = _uiState.value.isNewRecordLive
                val soundEnabled = _uiState.value.settings.soundEnabled
                val autoBackupEnabled = _uiState.value.settings.autoBackupEnabled
                var ended = false
                var completedMatch = false
                var ateSomething = false

                while (accumulatorMs >= tickInterval && !ended) {
                    accumulatorMs -= tickInterval
                    val result = engine.step()
                    tickState = result.state
                    tickInterval = tickState.tickIntervalMs.coerceAtLeast(1L)

                    when (result.event) {
                        TickEvent.ATE_FOOD -> {
                            soundEngine.play(SoundEffect.EAT, soundEnabled)
                            result.eventPosition?.let { pos ->
                                particles = particles + spawnBurst(pos, isBonus = false)
                            }
                            if (tickState.score > initialModeBest) {
                                isNewRecordLive = true
                            }
                            storage.updateHighScoreIfNeeded(
                                tickState.mode,
                                tickState.difficulty,
                                tickState.score
                            )
                            stats = storage.getStats(tickState.mode, tickState.difficulty)
                            ateSomething = true
                        }
                        TickEvent.ATE_BONUS -> {
                            soundEngine.play(SoundEffect.BONUS, soundEnabled)
                            result.eventPosition?.let { pos ->
                                particles = particles + spawnBurst(pos, isBonus = true)
                            }
                            if (tickState.score > initialModeBest) {
                                isNewRecordLive = true
                            }
                            storage.updateHighScoreIfNeeded(
                                tickState.mode,
                                tickState.difficulty,
                                tickState.score
                            )
                            stats = storage.getStats(tickState.mode, tickState.difficulty)
                            ateSomething = true
                        }
                        TickEvent.GAME_OVER -> {
                            soundEngine.play(SoundEffect.GAME_OVER, soundEnabled)
                            if (tickState.score > initialModeBest) {
                                isNewRecordLive = true
                            }
                            val record = createMatchRecord(tickState, isNewRecordLive)
                            storage.clearSavedGame()
                            storage.recordMatchCompleted(record)
                            stats = storage.getStats(tickState.mode, tickState.difficulty)
                            matchHistory = storage.loadMatchHistory()
                            ended = true
                            completedMatch = true
                        }
                        TickEvent.VICTORY -> {
                            soundEngine.play(SoundEffect.VICTORY, soundEnabled)
                            result.eventPosition?.let { pos ->
                                particles = particles + spawnBurst(pos, isBonus = true)
                            }
                            if (tickState.score > initialModeBest) {
                                isNewRecordLive = true
                            }
                            val record = createMatchRecord(tickState, isNewRecordLive)
                            storage.clearSavedGame()
                            storage.recordMatchCompleted(record)
                            stats = storage.getStats(tickState.mode, tickState.difficulty)
                            matchHistory = storage.loadMatchHistory()
                            ended = true
                            completedMatch = true
                        }
                        TickEvent.MOVED, TickEvent.NONE -> Unit
                    }
                }

                val progress = if (ended) {
                    1f
                } else {
                    (accumulatorMs.toFloat() / tickInterval.toFloat()).coerceIn(0f, 1f)
                }

                _uiState.update {
                    it.copy(
                        gameState = tickState,
                        stats = stats,
                        matchHistory = matchHistory,
                        savedGame = if (ended) null else it.savedGame,
                        isRestoredSession = if (ended) false else it.isRestoredSession,
                        tickProgress = progress,
                        particles = particles,
                        isNewRecordLive = isNewRecordLive
                    )
                }

                if (!ended && (ateSomething || matchElapsedMs - lastCheckpointMs >= CHECKPOINT_INTERVAL_MS)) {
                    persistCurrentSession(synchronous = false)
                }

                if (completedMatch && autoBackupEnabled && backupManager.isAutoBackupSupported()) {
                    syncAutoBackup(silent = true)
                }

                if (ended) {
                    accumulatorMs = 0L
                    break
                }
            }
            gameLoopJob = null
        }
    }

    private fun createMatchRecord(state: SnakeGameState, isNewRecord: Boolean): MatchRecord {
        val nowMs = System.currentTimeMillis()
        val id = "$nowMs-${Random.nextInt(10000, 99999)}"
        return MatchRecord(
            id = id,
            playedAt = nowMs,
            mode = state.mode,
            difficulty = state.difficulty,
            score = state.score,
            length = state.snake.size,
            applesEaten = state.applesEaten,
            bonusEaten = state.bonusEaten,
            durationSec = (matchElapsedMs / 1000L).toInt().coerceAtLeast(1),
            endReason = state.endReason,
            isNewRecord = isNewRecord
        )
    }

    private fun stopLoop() {
        gameLoopJob?.cancel()
        gameLoopJob = null
    }

    private fun spawnBurst(position: GridPoint, isBonus: Boolean): List<BurstParticle> {
        val count = if (isBonus) 16 else 10
        val centerX = position.x + 0.5f
        val centerY = position.y + 0.5f
        return List(count) { i ->
            val angle = (2.0 * PI * i / count) + (Random.nextDouble() - 0.5) * 0.4
            val speed = (if (isBonus) 2.6f else 2.0f) + Random.nextFloat() * 2.2f
            val maxLife = if (isBonus) 0.52f else 0.36f
            BurstParticle(
                x = centerX,
                y = centerY,
                vx = (cos(angle) * speed).toFloat(),
                vy = (sin(angle) * speed).toFloat(),
                life = maxLife,
                maxLife = maxLife,
                isBonus = isBonus
            )
        }
    }

    private fun updateParticles(
        particles: List<BurstParticle>,
        deltaSec: Float
    ): List<BurstParticle> {
        if (particles.isEmpty()) return particles
        return particles.mapNotNull { p ->
            val remaining = p.life - deltaSec
            if (remaining <= 0f) {
                null
            } else {
                p.copy(
                    x = p.x + p.vx * deltaSec,
                    y = p.y + p.vy * deltaSec,
                    vx = p.vx * 0.94f,
                    vy = p.vy * 0.94f,
                    life = remaining
                )
            }
        }
    }

    override fun onCleared() {
        cancelCountdown()
        if (engine.currentState.status == GameStatus.PLAYING || engine.currentState.status == GameStatus.PAUSED) {
            persistCurrentSession(synchronous = true)
        }
        stopLoop()
        soundEngine.release()
        super.onCleared()
    }

    companion object {
        private const val FRAME_DELAY_MS = 16L
        private const val MAX_FRAME_DELTA_MS = 100L
        private const val CHECKPOINT_INTERVAL_MS = 3000L
        private const val COUNTDOWN_STEP_MS = 450L
    }
}
