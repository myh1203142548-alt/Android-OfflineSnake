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
    private var accumulatorMs: Long = 0L
    private var matchElapsedMs: Long = 0L

    private val _uiState: MutableStateFlow<SnakeUiState>
    val uiState: StateFlow<SnakeUiState>

    init {
        val settings = storage.loadSettings()
        val initialState = engine.reset(settings.mode, settings.difficulty)
        val stats = storage.getStats(settings.mode, settings.difficulty)
        val history = storage.loadMatchHistory()
        initialModeBest = stats.currentModeBest
        _uiState = MutableStateFlow(
            SnakeUiState(
                gameState = initialState,
                settings = settings,
                stats = stats,
                matchHistory = history,
                tickProgress = 1f,
                particles = emptyList(),
                showSettings = false,
                showBackupSheet = false,
                autoBackupStatus = buildAutoBackupStatus(settings.autoBackupEnabled),
                pendingRestore = null,
                feedbackMessage = null,
                isNewRecordLive = false
            )
        )
        uiState = _uiState.asStateFlow()
    }

    fun onDirection(direction: Direction) {
        val current = _uiState.value
        if (current.showSettings || current.showBackupSheet) return
        val wasReady = current.gameState.status == GameStatus.READY
        val accepted = engine.handleDirectionInput(direction)
        if (!accepted) return

        val updatedState = engine.currentState
        if (wasReady && updatedState.status == GameStatus.PLAYING) {
            accumulatorMs = 0L
            matchElapsedMs = 0L
            _uiState.update {
                it.copy(
                    gameState = updatedState,
                    tickProgress = 0f
                )
            }
            soundEngine.play(SoundEffect.TURN, current.settings.soundEnabled)
            startLoop()
        } else {
            _uiState.update { it.copy(gameState = updatedState) }
            soundEngine.play(SoundEffect.TURN, current.settings.soundEnabled)
        }
    }

    fun startGame() {
        val current = _uiState.value
        if (current.gameState.status == GameStatus.READY) {
            accumulatorMs = 0L
            matchElapsedMs = 0L
            val started = engine.startIfReady()
            _uiState.update {
                it.copy(
                    gameState = started,
                    tickProgress = 0f,
                    showSettings = false,
                    showBackupSheet = false
                )
            }
            startLoop()
        } else if (current.gameState.status == GameStatus.PAUSED) {
            resumeGame()
        } else if (
            current.gameState.status == GameStatus.GAME_OVER ||
            current.gameState.status == GameStatus.VICTORY
        ) {
            restartGame(autoStart = true)
        }
    }

    fun restartGame(autoStart: Boolean = true) {
        stopLoop()
        accumulatorMs = 0L
        matchElapsedMs = 0L
        val settings = _uiState.value.settings
        val freshStats = storage.getStats(settings.mode, settings.difficulty)
        initialModeBest = freshStats.currentModeBest
        engine.reset(settings.mode, settings.difficulty)
        val state = if (autoStart) engine.startIfReady() else engine.currentState
        _uiState.update {
            it.copy(
                gameState = state,
                stats = freshStats,
                tickProgress = if (autoStart) 0f else 1f,
                particles = emptyList(),
                showSettings = false,
                showBackupSheet = false,
                isNewRecordLive = false
            )
        }
        if (autoStart) {
            startLoop()
        }
    }

    fun togglePause() {
        val status = _uiState.value.gameState.status
        when (status) {
            GameStatus.PLAYING -> pauseGame()
            GameStatus.PAUSED -> resumeGame()
            GameStatus.READY -> startGame()
            GameStatus.GAME_OVER, GameStatus.VICTORY -> restartGame(autoStart = true)
        }
    }

    fun pauseGame() {
        if (engine.currentState.status != GameStatus.PLAYING) return
        stopLoop()
        val paused = engine.pause()
        _uiState.update { it.copy(gameState = paused) }
    }

    fun resumeGame() {
        if (engine.currentState.status != GameStatus.PAUSED) return
        if (_uiState.value.showSettings || _uiState.value.showBackupSheet) return
        val resumed = engine.resume()
        _uiState.update { it.copy(gameState = resumed) }
        startLoop()
    }

    fun pauseForBackground() {
        if (engine.currentState.status == GameStatus.PLAYING) {
            pauseGame()
        }
    }

    fun openSettings() {
        if (engine.currentState.status == GameStatus.PLAYING) {
            pauseGame()
        }
        val settings = _uiState.value.settings
        _uiState.update {
            it.copy(
                showSettings = true,
                showBackupSheet = false,
                stats = storage.getStats(settings.mode, settings.difficulty),
                matchHistory = storage.loadMatchHistory()
            )
        }
    }

    fun closeSettings() {
        _uiState.update { it.copy(showSettings = false) }
    }

    fun openBackupSheet() {
        if (engine.currentState.status == GameStatus.PLAYING) {
            pauseGame()
        }
        val settings = _uiState.value.settings
        _uiState.update {
            it.copy(
                showSettings = false,
                showBackupSheet = true,
                stats = storage.getStats(settings.mode, settings.difficulty),
                matchHistory = storage.loadMatchHistory(),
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
        if (!storage.hasAnyBattleData()) {
            _uiState.update {
                it.copy(feedbackMessage = "暂无对战数据，完成一局后再备份")
            }
            return
        }
        syncAutoBackup(silent = false)
    }

    fun defaultExportFileName(): String = backupManager.defaultExportFileName()

    fun exportBackupToUri(uri: Uri) {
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
        if (!storage.hasAnyBattleData()) {
            _uiState.update {
                it.copy(feedbackMessage = "暂无对战数据，完成一局后再分享")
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
        if (!storage.hasAnyBattleData()) {
            _uiState.update {
                it.copy(feedbackMessage = "暂无对战数据，完成一局后再生成口令")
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
        storage.applyBackupSnapshot(
            snapshot = pending.snapshot,
            strategy = strategy,
            restoreSettings = restoreSettings
        )
        val updatedSettings = storage.loadSettings()
        val updatedStats = storage.getStats(updatedSettings.mode, updatedSettings.difficulty)
        val updatedHistory = storage.loadMatchHistory()
        initialModeBest = updatedStats.currentModeBest

        val modeOrDiffChanged =
            updatedSettings.mode != prevSettings.mode ||
                updatedSettings.difficulty != prevSettings.difficulty

        if (modeOrDiffChanged) {
            stopLoop()
            accumulatorMs = 0L
            matchElapsedMs = 0L
            val resetState = engine.reset(updatedSettings.mode, updatedSettings.difficulty)
            _uiState.update {
                it.copy(
                    gameState = resetState,
                    settings = updatedSettings,
                    stats = updatedStats,
                    matchHistory = updatedHistory,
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
                    isNewRecordLive = false,
                    pendingRestore = null,
                    autoBackupStatus = buildAutoBackupStatus(updatedSettings.autoBackupEnabled),
                    feedbackMessage = "已成功恢复对战数据（${updatedStats.totalGames} 局记录）"
                )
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
        stopLoop()
        accumulatorMs = 0L
        matchElapsedMs = 0L
        val freshState = engine.reset(updatedSettings.mode, updatedSettings.difficulty)
        val freshStats = storage.getStats(updatedSettings.mode, updatedSettings.difficulty)
        initialModeBest = freshStats.currentModeBest
        _uiState.update {
            it.copy(
                gameState = freshState,
                settings = updatedSettings,
                stats = freshStats,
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
                        }
                        TickEvent.GAME_OVER -> {
                            soundEngine.play(SoundEffect.GAME_OVER, soundEnabled)
                            if (tickState.score > initialModeBest) {
                                isNewRecordLive = true
                            }
                            val record = createMatchRecord(tickState, isNewRecordLive)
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
                        tickProgress = progress,
                        particles = particles,
                        isNewRecordLive = isNewRecordLive
                    )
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
        stopLoop()
        soundEngine.release()
        super.onCleared()
    }

    companion object {
        private const val FRAME_DELAY_MS = 16L
        private const val MAX_FRAME_DELTA_MS = 100L
    }
}
