package com.accountingapp.app.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

private fun style(size: Int, weight: FontWeight = FontWeight.Normal, lineHeight: TextUnit = (size * 3 / 2).sp) = TextStyle(
    fontFamily = FontFamily.Default,
    fontSize = size.sp,
    fontWeight = weight,
    lineHeight = lineHeight,
)

/**
 * System font only. Base size 16sp with line height 1.5.
 * `headlineMedium` is the style of the main amount of a page: the largest and bold (36sp in the home frames).
 */
val TealFinanceTypography = Typography(
    headlineLarge = style(32, FontWeight.Bold),
    headlineMedium = style(36, FontWeight.Bold, 44.sp),
    headlineSmall = style(24, FontWeight.SemiBold),
    titleLarge = style(22, FontWeight.SemiBold),
    titleMedium = style(18, FontWeight.SemiBold),
    titleSmall = style(16, FontWeight.Medium),
    bodyLarge = style(16),
    bodyMedium = style(14),
    bodySmall = style(12),
    labelLarge = style(14, FontWeight.Medium),
    labelMedium = style(12, FontWeight.Medium),
    labelSmall = style(11, FontWeight.Medium),
)
