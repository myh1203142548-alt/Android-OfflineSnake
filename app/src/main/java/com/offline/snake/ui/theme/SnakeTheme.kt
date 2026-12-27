package com.offline.snake.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.offline.snake.model.GameTheme

@Immutable
data class SnakePalette(
    val theme: GameTheme,
    val isDark: Boolean,
    val isRetro: Boolean,
    val background: Color,
    val backgroundAccent: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val border: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val accent: Color,
    val onAccent: Color,
    val boardFrame: Color,
    val boardBorder: Color,
    val tileLight: Color,
    val tileDark: Color,
    val snakeHead: Color,
    val snakeBodyStart: Color,
    val snakeBodyEnd: Color,
    val snakeOutline: Color,
    val snakeEye: Color,
    val snakeEyeHighlight: Color,
    val tongue: Color,
    val food: Color,
    val foodGlow: Color,
    val foodLeaf: Color,
    val bonusFood: Color,
    val bonusGlow: Color,
    val obstacleFill: Color,
    val obstacleHighlight: Color,
    val obstacleShadow: Color,
    val gold: Color,
    val danger: Color,
    val overlayScrim: Color,
    val dpadButton: Color,
    val dpadButtonPressed: Color,
    val dpadIcon: Color
)

fun paletteFor(theme: GameTheme): SnakePalette = when (theme) {
    GameTheme.NEON_DARK -> SnakePalette(
        theme = theme,
        isDark = true,
        isRetro = false,
        background = Color(0xFF0B1020),
        backgroundAccent = Color(0xFF141D36),
        surface = Color(0xFF151E35),
        surfaceElevated = Color(0xFF1D2946),
        border = Color(0xFF2B3B61),
        textPrimary = Color(0xFFF1F5F9),
        textSecondary = Color(0xFF94A3B8),
        accent = Color(0xFF10B981),
        onAccent = Color(0xFF052E1C),
        boardFrame = Color(0xFF0F172A),
        boardBorder = Color(0xFF2C3E66),
        tileLight = Color(0xFF15203A),
        tileDark = Color(0xFF111A30),
        snakeHead = Color(0xFF34D399),
        snakeBodyStart = Color(0xFF10B981),
        snakeBodyEnd = Color(0xFF047857),
        snakeOutline = Color(0xFF064E3B),
        snakeEye = Color(0xFF0B1020),
        snakeEyeHighlight = Color(0xFFFFFFFF),
        tongue = Color(0xFFFF5A79),
        food = Color(0xFFFF5A79),
        foodGlow = Color(0x55FF5A79),
        foodLeaf = Color(0xFF34D399),
        bonusFood = Color(0xFFFBBF24),
        bonusGlow = Color(0x66FBBF24),
        obstacleFill = Color(0xFF3B4D75),
        obstacleHighlight = Color(0xFF5A71A3),
        obstacleShadow = Color(0xFF1F2B47),
        gold = Color(0xFFFBBF24),
        danger = Color(0xFFFB7185),
        overlayScrim = Color(0xCC0A0F1E),
        dpadButton = Color(0xFF1C2742),
        dpadButtonPressed = Color(0xFF10B981),
        dpadIcon = Color(0xFFE2E8F0)
    )

    GameTheme.RETRO_LCD -> SnakePalette(
        theme = theme,
        isDark = false,
        isRetro = true,
        background = Color(0xFFC2CE9A),
        backgroundAccent = Color(0xFFB1BF85),
        surface = Color(0xFFB2C184),
        surfaceElevated = Color(0xFFA3B375),
        border = Color(0xFF47572A),
        textPrimary = Color(0xFF1F2C12),
        textSecondary = Color(0xFF3C4D22),
        accent = Color(0xFF283A14),
        onAccent = Color(0xFFD5E1A8),
        boardFrame = Color(0xFF7D8E4E),
        boardBorder = Color(0xFF2B3B16),
        tileLight = Color(0xFFB9C982),
        tileDark = Color(0xFFAFBF79),
        snakeHead = Color(0xFF1B280D),
        snakeBodyStart = Color(0xFF263814),
        snakeBodyEnd = Color(0xFF344B1D),
        snakeOutline = Color(0xFF131D08),
        snakeEye = Color(0xFFC7D691),
        snakeEyeHighlight = Color(0xFFDCE7AF),
        tongue = Color(0xFF1B280D),
        food = Color(0xFF1E2D0F),
        foodGlow = Color(0x281E2D0F),
        foodLeaf = Color(0xFF354B1D),
        bonusFood = Color(0xFF2B3C14),
        bonusGlow = Color(0x382B3C14),
        obstacleFill = Color(0xFF4E5F30),
        obstacleHighlight = Color(0xFF6B7E47),
        obstacleShadow = Color(0xFF2D3A17),
        gold = Color(0xFF354816),
        danger = Color(0xFF5D2118),
        overlayScrim = Color(0xD6C2CE9A),
        dpadButton = Color(0xFF9EB06F),
        dpadButtonPressed = Color(0xFF283A14),
        dpadIcon = Color(0xFF1F2C12)
    )

    GameTheme.FRESH_LIGHT -> SnakePalette(
        theme = theme,
        isDark = false,
        isRetro = false,
        background = Color(0xFFF3F8F2),
        backgroundAccent = Color(0xFFE3F0E0),
        surface = Color(0xFFFFFFFF),
        surfaceElevated = Color(0xFFEEF5EC),
        border = Color(0xFFC9DEC3),
        textPrimary = Color(0xFF1A2E1B),
        textSecondary = Color(0xFF536F55),
        accent = Color(0xFF16A34A),
        onAccent = Color(0xFFFFFFFF),
        boardFrame = Color(0xFF92C27E),
        boardBorder = Color(0xFF6DA658),
        tileLight = Color(0xFFDDF0C7),
        tileDark = Color(0xFFCFE6B6),
        snakeHead = Color(0xFF0E7A3E),
        snakeBodyStart = Color(0xFF16A34A),
        snakeBodyEnd = Color(0xFF22C55E),
        snakeOutline = Color(0xFF0A552A),
        snakeEye = Color(0xFF0B2413),
        snakeEyeHighlight = Color(0xFFFFFFFF),
        tongue = Color(0xFFEF4444),
        food = Color(0xFFEF4444),
        foodGlow = Color(0x44EF4444),
        foodLeaf = Color(0xFF16A34A),
        bonusFood = Color(0xFFF59E0B),
        bonusGlow = Color(0x55F59E0B),
        obstacleFill = Color(0xFF8C7A6B),
        obstacleHighlight = Color(0xFFAE9C8D),
        obstacleShadow = Color(0xFF665648),
        gold = Color(0xFFD97706),
        danger = Color(0xFFDC2626),
        overlayScrim = Color(0xD8F3F8F2),
        dpadButton = Color(0xFFFFFFFF),
        dpadButtonPressed = Color(0xFF16A34A),
        dpadIcon = Color(0xFF1A2E1B)
    )
}

val LocalSnakePalette = staticCompositionLocalOf { paletteFor(GameTheme.NEON_DARK) }

@Composable
fun OfflineSnakeTheme(
    theme: GameTheme,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(theme)
    val colorScheme = if (palette.isDark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            error = palette.danger
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.onAccent,
            background = palette.background,
            onBackground = palette.textPrimary,
            surface = palette.surface,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.surfaceElevated,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.border,
            error = palette.danger
        )
    }

    CompositionLocalProvider(LocalSnakePalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography(),
            content = content
        )
    }
}
