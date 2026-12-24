package com.vg.aistudio.ui

import android.os.Build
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class AppThemeMode(val storageValue: String, val displayName: String) {
    PINK("pink", "Pink"),
    BLACK("black", "Black"),
    RED("red", "Red"),
    WHITE("white", "White");

    companion object {
        fun fromStorage(value: String?): AppThemeMode =
            entries.firstOrNull { it.storageValue.equals(value, ignoreCase = true) } ?: PINK
    }
}

enum class ConnectionState {
    CONNECTED,
    DISCONNECTED,
    CHECKING
}

@Immutable
data class LiquidGlassPalette(
    val mode: AppThemeMode,
    val isLight: Boolean,
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val orbOne: Color,
    val orbTwo: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassBorder: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val bubbleUser: Color,
    val bubbleAi: Color,
    val statusGreen: Color = Color(0xFF10B981),
    val statusRed: Color = Color(0xFFEF4444),
    val statusYellow: Color = Color(0xFFF59E0B)
)

private fun paletteFor(mode: AppThemeMode): LiquidGlassPalette = when (mode) {
    AppThemeMode.PINK -> LiquidGlassPalette(
        mode = mode,
        isLight = true,
        bgTop = Color(0xFFFFD6EC),
        bgMid = Color(0xFFE6C8FF),
        bgBottom = Color(0xFF9ACBFF),
        orbOne = Color(0x55FF4FA3),
        orbTwo = Color(0x557B2FF7),
        glassSurface = Color(0x99FFFFFF),
        glassSurfaceStrong = Color(0xCCFFFFFF),
        glassBorder = Color(0xEEFFFFFF),
        glowPrimary = Color(0xFFEC2F96),
        glowSecondary = Color(0xFF7B2FF7),
        textPrimary = Color(0xFF1A1426),
        textSecondary = Color(0xFF53486B),
        bubbleUser = Color(0xBBFFE0F2),
        bubbleAi = Color(0xCCFFFFFF)
    )
    AppThemeMode.BLACK -> LiquidGlassPalette(
        mode = mode,
        isLight = false,
        bgTop = Color(0xFF05070E),
        bgMid = Color(0xFF0B1222),
        bgBottom = Color(0xFF061B26),
        orbOne = Color(0x4400E5FF),
        orbTwo = Color(0x446366F1),
        glassSurface = Color(0x66121C30),
        glassSurfaceStrong = Color(0x991A2842),
        glassBorder = Color(0xAA00E5FF),
        glowPrimary = Color(0xFF00E5FF),
        glowSecondary = Color(0xFF38BDF8),
        textPrimary = Color(0xFFF0F6FF),
        textSecondary = Color(0xFF9AAEC9),
        bubbleUser = Color(0x990A3B4F),
        bubbleAi = Color(0x88111A2B)
    )
    AppThemeMode.RED -> LiquidGlassPalette(
        mode = mode,
        isLight = false,
        bgTop = Color(0xFF14050B),
        bgMid = Color(0xFF280915),
        bgBottom = Color(0xFF19070F),
        orbOne = Color(0x55FF2E5B),
        orbTwo = Color(0x44FF8A00),
        glassSurface = Color(0x662C0F1B),
        glassSurfaceStrong = Color(0x993D1325),
        glassBorder = Color(0xAAFF4D79),
        glowPrimary = Color(0xFFFF2E5B),
        glowSecondary = Color(0xFFFF8A00),
        textPrimary = Color(0xFFFFF0F4),
        textSecondary = Color(0xFFD8A8B6),
        bubbleUser = Color(0x99611229),
        bubbleAi = Color(0x88240C16)
    )
    AppThemeMode.WHITE -> LiquidGlassPalette(
        mode = mode,
        isLight = true,
        bgTop = Color(0xFFF8FAFF),
        bgMid = Color(0xFFEDF4FF),
        bgBottom = Color(0xFFE0F2FE),
        orbOne = Color(0x443B82F6),
        orbTwo = Color(0x4406B6D4),
        glassSurface = Color(0xB8FFFFFF),
        glassSurfaceStrong = Color(0xE6FFFFFF),
        glassBorder = Color(0xEEFFFFFF),
        glowPrimary = Color(0xFF2563EB),
        glowSecondary = Color(0xFF06B6D4),
        textPrimary = Color(0xFF111827),
        textSecondary = Color(0xFF4B5563),
        bubbleUser = Color(0xCCDBEAFE),
        bubbleAi = Color(0xE6FFFFFF)
    )
}

val LocalLiquidGlass = staticCompositionLocalOf { paletteFor(AppThemeMode.PINK) }

fun Modifier.safeGlassBlur(radius: Dp = 14.dp): Modifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) this.blur(radius) else this

fun Modifier.liquidGlassSurface(
    palette: LiquidGlassPalette,
    cornerRadius: Dp = 20.dp,
    strong: Boolean = false,
    elevation: Dp = 6.dp
): Modifier {
    val shape = RoundedCornerShape(cornerRadius)
    val fill = if (strong) palette.glassSurfaceStrong else palette.glassSurface
    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = palette.glowPrimary.copy(alpha = 0.22f),
            spotColor = palette.glowSecondary.copy(alpha = 0.28f)
        )
        .clip(shape)
        .background(fill, shape)
        .border(
            width = 1.2.dp,
            brush = Brush.linearGradient(
                listOf(
                    palette.glassBorder,
                    palette.glowPrimary.copy(alpha = 0.40f),
                    palette.glowSecondary.copy(alpha = 0.50f)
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
            onPrimary = Color(0xFF070A12),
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
