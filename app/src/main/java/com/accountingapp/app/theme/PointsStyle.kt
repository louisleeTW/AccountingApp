package com.accountingapp.app.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The balance line of the balance card of the points account page: 44 high (frame node 214:164). */
val TEAL_FINANCE_POINTS_BALANCE_LINE: Dp = 44.dp

/** The balance of the points account page: 32 Bold (`headlineLarge`) on the 44 high line of `headlineMedium` (frame nodes 214:164, 214:1646). */
fun tealFinancePointsBalanceTextStyle(typography: Typography): TextStyle = typography.headlineLarge.copy(lineHeight = typography.headlineMedium.lineHeight)

/**
 * The points of a record card: an increase takes the success colour and a decrease the danger colour (frame nodes 214:180,
 * 214:195), the same roles as an income and an expense amount.
 */
fun tealFinancePointsColor(isIncrease: Boolean, scheme: ColorScheme, extra: TealFinanceExtraColors): Color =
    if (isIncrease) extra.success else scheme.error
