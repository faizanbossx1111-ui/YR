package com.vg.aistudio.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class AppThemeMode(val storageValue: String, val displayName: String) {
    PINK("pink", "Pink Theme"),
    BLACK("black", "Black Theme"),
    RED("red", "Red Theme"),
    WHITE("white", "White Theme");

    companion object {
        fun fromStorage(value: String?): AppThemeMode =
            entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) } ?: PINK
    }
}

@Immutable
data class LiquidGlassPalette(
    val mode: AppThemeMode,
    val isLight: Boolean,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassBorder: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val bubbleUser: Color,
    val bubbleAi: Color
)

private fun paletteFor(mode: AppThemeMode): LiquidGlassPalette = when (mode) {
    AppThemeMode.PINK -> LiquidGlassPalette(
        mode = mode,
        isLight = true,
        bgTop = Color(0xFFFFEEF6),
        bgMid = Color(0xFFF6E7FF),
        bgBottom = Color(0xFFE7F7FF),
        glassSurface = Color(0xB8FFFFFF),
        glassSurfaceStrong = Color(0xD8FFFFFF),
        glassBorder = Color(0xCCFF8EC7),
        glowPrimary = Color(0xFFFF5FA2),
        glowSecondary = Color(0xFF00D4FF),
        textPrimary = Color(0xFF1D1B22),
        textSecondary = Color(0xFF5D5668),
        bubbleUser = Color(0xCCFFE0EE),
        bubbleAi = Color(0xCCFFFFFF)
    )
    AppThemeMode.BLACK -> LiquidGlassPalette(
        mode = mode,
        isLight = false,
        bgTop = Color(0xFF070A12),
        bgMid = Color(0xFF0E1422),
        bgBottom = Color(0xFF0A1924),
        glassSurface = Color(0x66162033),
        glassSurfaceStrong = Color(0x991C2840),
        glassBorder = Color(0x8800E5FF),
        glowPrimary = Color(0xFF00E5FF),
        glowSecondary = Color(0xFF9D8CFF),
        textPrimary = Color(0xFFEBF2FF),
        textSecondary = Color(0xFF9AA9C2),
        bubbleUser = Color(0x880C3B4D),
        bubbleAi = Color(0x77141C2B)
    )
    AppThemeMode.RED -> LiquidGlassPalette(
        mode = mode,
        isLight = false,
        bgTop = Color(0xFF14070B),
        bgMid = Color(0xFF240B14),
        bgBottom = Color(0xFF190910),
        glassSurface = Color(0x662B1018),
        glassSurfaceStrong = Color(0x99381420),
        glassBorder = Color(0x99FF2E5B),
        glowPrimary = Color(0xFFFF2E5B),
        glowSecondary = Color(0xFFFFB74D),
        textPrimary = Color(0xFFFFEEF2),
        textSecondary = Color(0xFFD1A4B0),
        bubbleUser = Color(0x885C1428),
        bubbleAi = Color(0x7729111A)
    )
    AppThemeMode.WHITE -> LiquidGlassPalette(
        mode = mode,
        isLight = true,
        bgTop = Color(0xFFF7F9FC),
        bgMid = Color(0xFFEEF3FA),
        bgBottom = Color(0xFFE8F1F8),
        glassSurface = Color(0xCCFFFFFF),
        glassSurfaceStrong = Color(0xE6FFFFFF),
        glassBorder = Color(0xCC8CC8FF),
        glowPrimary = Color(0xFF3B82F6),
        glowSecondary = Color(0xFF00C2D1),
        textPrimary = Color(0xFF14181F),
        textSecondary = Color(0xFF526071),
        bubbleUser = Color(0xCCE0EEFF),
        bubbleAi = Color(0xD8FFFFFF)
    )
}

val LocalLiquidGlass = staticCompositionLocalOf { paletteFor(AppThemeMode.PINK) }

fun Modifier.liquidGlassCard(
    palette: LiquidGlassPalette,
    cornerRadius: Dp = 20.dp,
    strong: Boolean = false
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val fill = if (strong) palette.glassSurfaceStrong else palette.glassSurface
    return this
        .clip(shape)
        .background(fill, shape)
        .border(
            width = 1.2.dp,
            brush = Brush.linearGradient(
                listOf(
                    palette.glassBorder,
                    palette.glowSecondary.copy(alpha = 0.55f),
                    palette.glassBorder.copy(alpha = 0.45f)
                )
            ),
            shape = shape
        )
}

@Composable
fun VGAIStudioTheme(
    themeMode: AppThemeMode = AppThemeMode.PINK,
    content: @Composable () -> Unit
) {
    val palette = paletteFor(themeMode)
    val colorScheme = if (palette.isLight) {
        lightColorScheme(
            primary = palette.glowPrimary,
            onPrimary = Color.White,
            secondary = palette.glowSecondary,
            background = palette.bgTop,
            onBackground = palette.textPrimary,
            surface = palette.glassSurfaceStrong,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.glassSurface,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.glassBorder
        )
    } else {
        darkColorScheme(
            primary = palette.glowPrimary,
            onPrimary = Color(0xFF0B0E14),
            secondary = palette.glowSecondary,
            background = palette.bgTop,
            onBackground = palette.textPrimary,
            surface = palette.glassSurfaceStrong,
            onSurface = palette.textPrimary,
            surfaceVariant = palette.glassSurface,
            onSurfaceVariant = palette.textSecondary,
            outline = palette.glassBorder
        )
    }

    CompositionLocalProvider(LocalLiquidGlass provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content
        )
    }
}
