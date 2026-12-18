package io.github.eliaxzen.cofre.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// System font (no bundled/network fonts). Scale: 12 / 14 / 16 / 20 / 28.
private fun style(
    size: Int,
    weight: FontWeight,
    lineHeight: Int,
    tracking: Double = 0.0,
) = TextStyle(
    fontFamily = FontFamily.Default,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = lineHeight.sp,
    letterSpacing = tracking.sp,
)

internal val CofreTypography =
    Typography(
        headlineMedium = style(28, FontWeight.Bold, 34, -0.4),
        titleLarge = style(20, FontWeight.SemiBold, 26, -0.2),
        titleMedium = style(16, FontWeight.SemiBold, 22),
        bodyLarge = style(16, FontWeight.Normal, 22),
        bodyMedium = style(14, FontWeight.Normal, 20),
        labelLarge = style(16, FontWeight.SemiBold, 22),
        labelMedium = style(14, FontWeight.Medium, 18),
        labelSmall = style(12, FontWeight.Medium, 16, 0.2),
    )
