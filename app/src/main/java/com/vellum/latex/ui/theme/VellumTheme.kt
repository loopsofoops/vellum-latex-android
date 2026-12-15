package com.vellum.latex.ui.theme

import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.sp

@Immutable
data class VellumPalette(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val surfaceTranslucent: Color,
    val recessed: Color,
    val inkPrimary: Color,
    val inkSecondary: Color,
    val inkTertiary: Color,
    val accent: Color,
    val accentSoft: Color,
    val hairline: Color,
    val syntaxCommand: Color,
    val syntaxDelimiter: Color,
    val syntaxComment: Color,
    val syntaxMathTint: Color,
    val syntaxBraceHighlight: Color,
    val warning: Color,
    val danger: Color,
    val success: Color
)

val LightVellumPalette = VellumPalette(
    isDark = false,
    canvas = Color(0xFFFAF9F6),
    surface = Color(0xFFFFFFFF),
    surfaceTranslucent = Color(0xEEFFFFFF),
    recessed = Color(0xFFF1EFEA),
    inkPrimary = Color(0xFF1A1A1D),
    inkSecondary = Color(0xFF6E6E73),
    inkTertiary = Color(0xFF9A9AA0),
    accent = Color(0xFF0066CC),
    accentSoft = Color(0x160066CC),
    hairline = Color(0x14000000),
    syntaxCommand = Color(0xFF3E5C8A),
    syntaxDelimiter = Color(0x886E6E73),
    syntaxComment = Color(0xFF8E8E93),
    syntaxMathTint = Color(0x0A0066CC),
    syntaxBraceHighlight = Color(0x240066CC),
    warning = Color(0xFFD97706),
    danger = Color(0xFFD93025),
    success = Color(0xFF1E8E3E)
)

val DarkVellumPalette = VellumPalette(
    isDark = true,
    canvas = Color(0xFF121214),
    surface = Color(0xFF1C1C1F),
    surfaceTranslucent = Color(0xEE1C1C1F),
    recessed = Color(0xFF252529),
    inkPrimary = Color(0xFFF2F2F7),
    inkSecondary = Color(0xFF9898A0),
    inkTertiary = Color(0xFF63636B),
    accent = Color(0xFF409CFF),
    accentSoft = Color(0x22409CFF),
    hairline = Color(0x1AFFFFFF),
    syntaxCommand = Color(0xFF8AB4F8),
    syntaxDelimiter = Color(0x889898A0),
    syntaxComment = Color(0xFF6E6E75),
    syntaxMathTint = Color(0x14409CFF),
    syntaxBraceHighlight = Color(0x30409CFF),
    warning = Color(0xFFFBBF24),
    danger = Color(0xFFFF5A5F),
    success = Color(0xFF34C759)
)

val LocalVellumPalette = staticCompositionLocalOf { LightVellumPalette }

val VellumTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 30.sp, letterSpacing = (-0.6).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, letterSpacing = (-0.15).sp),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 14.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 0.1.sp),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.2.sp)
)

@Composable
fun VellumTheme(
    themeMode: Int = 0, // 0=system, 1=light, 2=dark
    content: @Composable () -> Unit
) {
    val useDark = when (themeMode) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val palette = if (useDark) DarkVellumPalette else LightVellumPalette
    val colorScheme = if (useDark) {
        darkColorScheme(
            primary = palette.accent,
            background = palette.canvas,
            surface = palette.surface,
            surfaceVariant = palette.recessed,
            onPrimary = Color.White,
            onBackground = palette.inkPrimary,
            onSurface = palette.inkPrimary,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.hairline
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            background = palette.canvas,
            surface = palette.surface,
            surfaceVariant = palette.recessed,
            onPrimary = Color.White,
            onBackground = palette.inkPrimary,
            onSurface = palette.inkPrimary,
            onSurfaceVariant = palette.inkSecondary,
            outline = palette.hairline
        )
    }

    CompositionLocalProvider(LocalVellumPalette provides palette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VellumTypography,
            content = content
        )
    }
}

object VellumHaptics {
    var enabled: Boolean = true

    fun tap(view: View) {
        if (!enabled) return
        try { view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) } catch (_: Exception) {}
    }

    fun tick(view: View) {
        if (!enabled) return
        try { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK) } catch (_: Exception) {}
    }

    fun confirm(view: View) {
        if (!enabled) return
        try { view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS) } catch (_: Exception) {}
    }
}
