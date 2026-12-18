package io.github.eliaxzen.cofre.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.Color

/** Palette tokens. Background is pure black so OLED pixels switch off. */
object CofreColors {
    val Background = Color(0xFF000000)
    val Surface = Color(0xFF0C0C0E)
    val SurfaceRaised = Color(0xFF1A1A1D)
    val Outline = Color(0xFF2C2C30)
    val TextPrimary = Color(0xFFF5F5F7)
    val TextSecondary = Color(0xFF9C9CA3) // 7.4:1 on black
    val Accent = Color(0xFF0A84FF) // 5.9:1 on black
    val OnAccent = Color(0xFF000000)
    val Danger = Color(0xFFFF453A)
    val Favorite = Color(0xFFFFD60A)
}

internal val CofreColorScheme =
    darkColorScheme(
        primary = CofreColors.Accent,
        onPrimary = CofreColors.OnAccent,
        background = CofreColors.Background,
        onBackground = CofreColors.TextPrimary,
        surface = CofreColors.Background,
        onSurface = CofreColors.TextPrimary,
        surfaceVariant = CofreColors.SurfaceRaised,
        onSurfaceVariant = CofreColors.TextSecondary,
        surfaceContainer = CofreColors.Surface,
        surfaceContainerHigh = CofreColors.SurfaceRaised,
        outline = CofreColors.Outline,
        outlineVariant = CofreColors.Outline,
        error = CofreColors.Danger,
    )
