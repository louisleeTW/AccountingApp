package com.accountingapp.app.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// The totals and the charts of the page 週期紀錄 (frames 240:2 to 240:3335 of the stage-4 design) and of the month charts.

/** The figure of a total (frame nodes 240:145, 240:148, 240:152, 240:155): 20 Bold. */
fun tealFinanceStatValueTextStyle(typography: Typography): TextStyle =
    typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 30.sp)
