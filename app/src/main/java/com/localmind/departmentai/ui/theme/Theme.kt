package com.localmind.departmentai.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.localmind.departmentai.domain.model.AppColorTheme

@Immutable
data class LinearTokens(
    val background: Color,
    val surface: Color,
    val surfaceElevated: Color,
    val interactive: Color,
    val text: Color,
    val textMuted: Color,
    val border: Color,
    val accent: Color,
    val accentText: Color,
    val success: Color,
    val warning: Color,
    val danger: Color,
    val info: Color,
    val isDark: Boolean
)

fun tokensForTheme(theme: AppColorTheme): LinearTokens = when (theme) {
    AppColorTheme.OBSIDIAN -> LinearTokens(
        background = Color(0xFF08090A),
        surface = Color(0xFF0F1011),
        surfaceElevated = Color(0xFF161719),
        interactive = Color(0xFF1C1E22),
        text = Color(0xFFF7F8F8),
        textMuted = Color(0xFF9297A1),
        border = Color(0x17FFFFFF),
        accent = Color(0xFF5E6AD2),
        accentText = Color(0xFFFFFFFF),
        success = Color(0xFF4CB782),
        warning = Color(0xFFD7A642),
        danger = Color(0xFFEB5757),
        info = Color(0xFF70A5EB),
        isDark = true
    )

    AppColorTheme.PURE_WHITE -> LinearTokens(
        background = Color(0xFFFFFFFF),
        surface = Color(0xFFF7F8FA),
        surfaceElevated = Color(0xFFEEEFF2),
        interactive = Color(0xFFE4E6EB),
        text = Color(0xFF0F172A),
        textMuted = Color(0xFF525866),
        border = Color(0x1F0F172A),
        accent = Color(0xFF18181B),
        accentText = Color(0xFFFFFFFF),
        success = Color(0xFF16794B),
        warning = Color(0xFF9A6700),
        danger = Color(0xFFC93535),
        info = Color(0xFF2563EB),
        isDark = false
    )

    AppColorTheme.MIDNIGHT_BLACK -> LinearTokens(
        background = Color(0xFF000000),
        surface = Color(0xFF0B0C0E),
        surfaceElevated = Color(0xFF141619),
        interactive = Color(0xFF1C1F24),
        text = Color(0xFFFAFAFA),
        textMuted = Color(0xFF9AA0AA),
        border = Color(0x1FFFFFFF),
        accent = Color(0xFF3B82F6),
        accentText = Color(0xFFFFFFFF),
        success = Color(0xFF34D399),
        warning = Color(0xFFFBBF24),
        danger = Color(0xFFF87171),
        info = Color(0xFF60A5FA),
        isDark = true
    )

    AppColorTheme.SLATE_COBALT -> LinearTokens(
        background = Color(0xFFF6F8FB),
        surface = Color(0xFFFFFFFF),
        surfaceElevated = Color(0xFFEFF3F8),
        interactive = Color(0xFFE2E8F0),
        text = Color(0xFF0F172A),
        textMuted = Color(0xFF475569),
        border = Color(0x1C0F172A),
        accent = Color(0xFF2563EB),
        accentText = Color(0xFFFFFFFF),
        success = Color(0xFF15803D),
        warning = Color(0xFFB45309),
        danger = Color(0xFFDC2626),
        info = Color(0xFF0284C7),
        isDark = false
    )

    AppColorTheme.FOREST_EMERALD -> LinearTokens(
        background = Color(0xFF07110E),
        surface = Color(0xFF0E1B17),
        surfaceElevated = Color(0xFF152621),
        interactive = Color(0xFF1D332C),
        text = Color(0xFFF2FBF7),
        textMuted = Color(0xFF94B0A5),
        border = Color(0x1AFFFFFF),
        accent = Color(0xFF10B981),
        accentText = Color(0xFF042419),
        success = Color(0xFF34D399),
        warning = Color(0xFFE5B34B),
        danger = Color(0xFFF87171),
        info = Color(0xFF5EEAD4),
        isDark = true
    )

    AppColorTheme.WARM_PAPER -> LinearTokens(
        background = Color(0xFFFAF7F2),
        surface = Color(0xFFFFFFFF),
        surfaceElevated = Color(0xFFF1ECE3),
        interactive = Color(0xFFE6DFD3),
        text = Color(0xFF1C1917),
        textMuted = Color(0xFF57534E),
        border = Color(0x1F1C1917),
        accent = Color(0xFFB45309),
        accentText = Color(0xFFFFFFFF),
        success = Color(0xFF15803D),
        warning = Color(0xFFA16207),
        danger = Color(0xFFB91C1C),
        info = Color(0xFF0369A1),
        isDark = false
    )

    AppColorTheme.GRAPHITE_ORANGE -> LinearTokens(
        background = Color(0xFF111214),
        surface = Color(0xFF181A1D),
        surfaceElevated = Color(0xFF212428),
        interactive = Color(0xFF2B2F35),
        text = Color(0xFFF5F6F7),
        textMuted = Color(0xFF9CA3AF),
        border = Color(0x1AFFFFFF),
        accent = Color(0xFFEA580C),
        accentText = Color(0xFFFFFFFF),
        success = Color(0xFF4ADE80),
        warning = Color(0xFFFACC15),
        danger = Color(0xFFF87171),
        info = Color(0xFF60A5FA),
        isDark = true
    )

    AppColorTheme.OCEAN_NAVY -> LinearTokens(
        background = Color(0xFF0A101D),
        surface = Color(0xFF111827),
        surfaceElevated = Color(0xFF1A2438),
        interactive = Color(0xFF22304A),
        text = Color(0xFFF8FAFC),
        textMuted = Color(0xFF94A3B8),
        border = Color(0x1AFFFFFF),
        accent = Color(0xFF38BDF8),
        accentText = Color(0xFF082032),
        success = Color(0xFF34D399),
        warning = Color(0xFFFBBF24),
        danger = Color(0xFFF87171),
        info = Color(0xFF7DD3FC),
        isDark = true
    )
}

val LocalLinearTokens = staticCompositionLocalOf { tokensForTheme(AppColorTheme.OBSIDIAN) }

object LinearTheme {
    val tokens: LinearTokens
        @Composable get() = LocalLinearTokens.current
}

private val LinearTypography = Typography(
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.02).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.01).sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 16.5.sp,
        lineHeight = 25.sp,
        letterSpacing = 0.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        letterSpacing = 0.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = 0.sp,
        fontFeatureSettings = "tnum"
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontFeatureSettings = "tnum"
    )
)

private val LinearShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(6.dp),
    medium = RoundedCornerShape(8.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp)
)

@Composable
fun LocalMindTheme(
    colorTheme: AppColorTheme = AppColorTheme.OBSIDIAN,
    content: @Composable () -> Unit
) {
    val tokens = tokensForTheme(colorTheme)
    val colorScheme = if (tokens.isDark) {
        darkColorScheme(
            primary = tokens.accent,
            onPrimary = tokens.accentText,
            primaryContainer = tokens.interactive,
            onPrimaryContainer = tokens.text,
            secondary = tokens.success,
            onSecondary = tokens.background,
            secondaryContainer = tokens.surfaceElevated,
            onSecondaryContainer = tokens.text,
            background = tokens.background,
            onBackground = tokens.text,
            surface = tokens.surface,
            onSurface = tokens.text,
            surfaceVariant = tokens.surfaceElevated,
            onSurfaceVariant = tokens.textMuted,
            outline = tokens.border,
            outlineVariant = tokens.border,
            error = tokens.danger,
            onError = Color.White,
            errorContainer = Color(0xFF2A1215),
            onErrorContainer = Color(0xFFFCA5A5)
        )
    } else {
        lightColorScheme(
            primary = tokens.accent,
            onPrimary = tokens.accentText,
            primaryContainer = tokens.surfaceElevated,
            onPrimaryContainer = tokens.text,
            secondary = tokens.success,
            onSecondary = Color.White,
            secondaryContainer = tokens.surfaceElevated,
            onSecondaryContainer = tokens.text,
            background = tokens.background,
            onBackground = tokens.text,
            surface = tokens.surface,
            onSurface = tokens.text,
            surfaceVariant = tokens.surfaceElevated,
            onSurfaceVariant = tokens.textMuted,
            outline = tokens.border,
            outlineVariant = tokens.border,
            error = tokens.danger,
            onError = Color.White,
            errorContainer = Color(0xFFFEE2E2),
            onErrorContainer = Color(0xFF7F1D1D)
        )
    }

    CompositionLocalProvider(LocalLinearTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LinearTypography,
            shapes = LinearShapes,
            content = content
        )
    }
}
