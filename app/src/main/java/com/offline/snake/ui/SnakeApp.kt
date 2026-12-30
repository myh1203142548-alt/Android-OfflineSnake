package com.offline.snake.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.offline.snake.engine.SnakeEngine
import com.offline.snake.model.Difficulty
import com.offline.snake.model.Direction
import com.offline.snake.model.GameMode
import com.offline.snake.model.GameSettings
import com.offline.snake.model.GameTheme
import com.offline.snake.model.HighScoreStats
import com.offline.snake.model.RestoreStrategy
import com.offline.snake.ui.components.BackupMigrationSheet
import com.offline.snake.ui.components.BoardOverlay
import com.offline.snake.ui.components.DPadControls
import com.offline.snake.ui.components.GameBoard
import com.offline.snake.ui.components.SettingsSheet
import com.offline.snake.ui.components.TopHud
import com.offline.snake.ui.theme.LocalSnakePalette
import com.offline.snake.ui.theme.OfflineSnakeTheme
import com.offline.snake.viewmodel.SnakeUiState
import com.offline.snake.viewmodel.SnakeViewModel

@Composable
fun SnakeApp(viewModel: SnakeViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            viewModel.exportBackupToUri(uri)
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.inspectBackupUri(uri)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        viewModel.pauseForBackground()
    }

    OfflineSnakeTheme(theme = uiState.settings.theme) {
        SnakeScreen(
            uiState = uiState,
            onDirection = viewModel::onDirection,
            onStart = viewModel::startGame,
            onResume = viewModel::resumeGame,
            onResumeSavedGame = viewModel::resumeSavedGame,
            onRestart = { viewModel.restartGame(autoStart = true) },
            onTogglePause = viewModel::togglePause,
            onToggleSound = { viewModel.setSoundEnabled(!uiState.settings.soundEnabled) },
            onOpenBackup = viewModel::openBackupSheet,
            onCloseBackup = viewModel::closeBackupSheet,
            onOpenSettings = viewModel::openSettings,
            onCloseSettings = viewModel::closeSettings,
            onSelectMode = viewModel::setMode,
            onSelectDifficulty = viewModel::setDifficulty,
            onSelectTheme = viewModel::setTheme,
            onToggleDPad = viewModel::setShowDPad,
            onSetSound = viewModel::setSoundEnabled,
            onToggleHaptics = viewModel::setHapticsEnabled,
            onResetStats = viewModel::resetStats,
            onToggleAutoBackup = viewModel::setAutoBackupEnabled,
            onManualAutoBackup = viewModel::triggerManualAutoBackup,
            onExportFile = {
                exportLauncher.launch(viewModel.defaultExportFileName())
            },
            onShareFile = {
                viewModel.prepareShareBackup { shareUri ->
                    runCatching {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/json"
                            putExtra(Intent.EXTRA_STREAM, shareUri)
                            putExtra(Intent.EXTRA_SUBJECT, "贪吃蛇离线对战存档")
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(
                            Intent.createChooser(sendIntent, "分享贪吃蛇对战存档")
                        )
                    }.onFailure {
                        viewModel.showMessage("未能拉起系统分享面板，请使用「导出存档文件」")
                    }
                }
            },
            onCopyMigrationCode = {
                val code = viewModel.buildMigrationCode()
                if (code != null) {
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    if (clipboard != null) {
                        clipboard.setPrimaryClip(ClipData.newPlainText("贪吃蛇迁移口令", code))
                        viewModel.showMessage("已复制迁移口令，可发送至新手机粘贴恢复")
                    } else {
                        viewModel.showMessage("无法访问系统剪贴板，请使用导出文件")
                    }
                }
            },
            onImportFile = {
                importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            onParseMigrationCode = viewModel::inspectMigrationCode,
            onReadClipboard = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
            },
            onConfirmRestore = viewModel::confirmRestore,
            onDismissRestorePreview = viewModel::dismissRestorePreview,
            onFeedbackConsumed = viewModel::clearFeedbackMessage
        )
    }
}

@Composable
fun SnakeScreen(
    uiState: SnakeUiState,
    onDirection: (Direction) -> Unit,
    onStart: () -> Unit,
    onResume: () -> Unit,
    onResumeSavedGame: () -> Unit,
    onRestart: () -> Unit,
    onTogglePause: () -> Unit,
    onToggleSound: () -> Unit,
    onOpenBackup: () -> Unit,
    onCloseBackup: () -> Unit,
    onOpenSettings: () -> Unit,
    onCloseSettings: () -> Unit,
    onSelectMode: (GameMode) -> Unit,
    onSelectDifficulty: (Difficulty) -> Unit,
    onSelectTheme: (GameTheme) -> Unit,
    onToggleDPad: (Boolean) -> Unit,
    onSetSound: (Boolean) -> Unit,
    onToggleHaptics: (Boolean) -> Unit,
    onResetStats: () -> Unit,
    onToggleAutoBackup: (Boolean) -> Unit,
    onManualAutoBackup: () -> Unit,
    onExportFile: () -> Unit,
    onShareFile: () -> Unit,
    onCopyMigrationCode: () -> Unit,
    onImportFile: () -> Unit,
    onParseMigrationCode: (String) -> Unit,
    onReadClipboard: () -> String?,
    onConfirmRestore: (RestoreStrategy, Boolean) -> Unit,
    onDismissRestorePreview: () -> Unit,
    onFeedbackConsumed: () -> Unit
) {
    val palette = LocalSnakePalette.current
    val view = LocalView.current
    val snackbarHostState = remember { SnackbarHostState() }

    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            val useDarkIcons = !palette.isDark
            controller.isAppearanceLightStatusBars = useDarkIcons
            controller.isAppearanceLightNavigationBars = useDarkIcons
        }
    }

    LaunchedEffect(uiState.feedbackMessage) {
        val message = uiState.feedbackMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        onFeedbackConsumed()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(palette.backgroundAccent, palette.background)
                )
            )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            TopHud(
                gameState = uiState.gameState,
                settings = uiState.settings,
                stats = uiState.stats,
                isNewRecordLive = uiState.isNewRecordLive,
                isRestoredSession = uiState.isRestoredSession,
                resumeCountdown = uiState.resumeCountdown,
                savedGame = uiState.savedGame,
                onToggleSound = onToggleSound,
                onTogglePause = onTogglePause,
                onOpenBackup = onOpenBackup,
                onOpenSettings = onOpenSettings
            )

            Spacer(modifier = Modifier.height(8.dp))

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                GameBoard(
                    gameState = uiState.gameState,
                    tickProgress = uiState.tickProgress,
                    particles = uiState.particles,
                    onSwipeDirection = onDirection,
                    overlayContent = {
                        BoardOverlay(
                            gameState = uiState.gameState,
                            isNewRecordLive = uiState.isNewRecordLive,
                            savedGame = uiState.savedGame,
                            isRestoredSession = uiState.isRestoredSession,
                            resumeCountdown = uiState.resumeCountdown,
                            onStart = onStart,
                            onResume = onResume,
                            onResumeSavedGame = onResumeSavedGame,
                            onRestart = onRestart,
                            onOpenSettings = onOpenSettings
                        )
                    }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            if (uiState.settings.showDPad) {
                DPadControls(
                    status = uiState.gameState.status,
                    hapticsEnabled = uiState.settings.hapticsEnabled,
                    onDirection = onDirection,
                    onCenterAction = onTogglePause
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "纯手势模式 · 在棋盘任意处滑动控制方向",
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) { data ->
            Snackbar(
                snackbarData = data,
                containerColor = palette.surfaceElevated,
                contentColor = palette.textPrimary,
                shape = RoundedCornerShape(14.dp)
            )
        }
    }

    if (uiState.showSettings) {
        SettingsSheet(
            settings = uiState.settings,
            stats = uiState.stats,
            historyCount = uiState.matchHistory.size,
            onDismiss = onCloseSettings,
            onSelectMode = onSelectMode,
            onSelectDifficulty = onSelectDifficulty,
            onSelectTheme = onSelectTheme,
            onToggleDPad = onToggleDPad,
            onToggleSound = onSetSound,
            onToggleHaptics = onToggleHaptics,
            onOpenBackup = onOpenBackup,
            onResetStats = onResetStats
        )
    }

    if (uiState.showBackupSheet) {
        BackupMigrationSheet(
            stats = uiState.stats,
            history = uiState.matchHistory,
            savedGame = uiState.savedGame,
            autoBackupStatus = uiState.autoBackupStatus,
            pendingRestore = uiState.pendingRestore,
            onDismiss = onCloseBackup,
            onToggleAutoBackup = onToggleAutoBackup,
            onManualAutoBackup = onManualAutoBackup,
            onExportFile = onExportFile,
            onShareFile = onShareFile,
            onCopyMigrationCode = onCopyMigrationCode,
            onImportFile = onImportFile,
            onParseMigrationCode = onParseMigrationCode,
            onReadClipboard = onReadClipboard,
            onConfirmRestore = onConfirmRestore,
            onDismissRestorePreview = onDismissRestorePreview
        )
    }
}

private fun previewUiState(theme: GameTheme): SnakeUiState {
    val engine = SnakeEngine()
    val state = engine.reset(GameMode.CLASSIC, Difficulty.NORMAL)
    return SnakeUiState(
        gameState = state,
        settings = GameSettings(theme = theme),
        stats = HighScoreStats(
            currentModeBest = 120,
            overallBest = 240,
            totalGames = 8,
            totalApplesEaten = 42,
            bestLength = 15
        )
    )
}

@Composable
private fun PreviewScreen(theme: GameTheme) {
    OfflineSnakeTheme(theme) {
        SnakeScreen(
            uiState = previewUiState(theme),
            onDirection = {}, onStart = {}, onResume = {}, onResumeSavedGame = {}, onRestart = {},
            onTogglePause = {}, onToggleSound = {}, onOpenBackup = {}, onCloseBackup = {},
            onOpenSettings = {}, onCloseSettings = {}, onSelectMode = {},
            onSelectDifficulty = {}, onSelectTheme = {}, onToggleDPad = {},
            onSetSound = {}, onToggleHaptics = {}, onResetStats = {},
            onToggleAutoBackup = {}, onManualAutoBackup = {}, onExportFile = {},
            onShareFile = {}, onCopyMigrationCode = {}, onImportFile = {},
            onParseMigrationCode = {}, onReadClipboard = { null },
            onConfirmRestore = { _, _ -> }, onDismissRestorePreview = {},
            onFeedbackConsumed = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun PreviewNeonDark() = PreviewScreen(GameTheme.NEON_DARK)

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun PreviewRetroLcd() = PreviewScreen(GameTheme.RETRO_LCD)

@Preview(showBackground = true, widthDp = 390, heightDp = 844)
@Composable
private fun PreviewFreshLight() = PreviewScreen(GameTheme.FRESH_LIGHT)
