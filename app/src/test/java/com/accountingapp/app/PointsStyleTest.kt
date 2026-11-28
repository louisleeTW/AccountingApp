package com.accountingapp.app

import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.accountingapp.app.theme.TEAL_FINANCE_POINTS_BALANCE_LINE
import com.accountingapp.app.theme.TealFinanceTypography
import com.accountingapp.app.theme.tealFinancePointsBalanceTextStyle
import kotlin.test.Test
import kotlin.test.assertEquals

/** The balance of the points account page (frame nodes 214:164, 214:1646): 32 Bold on a 44 high line. */
class PointsStyleTest {
    @Test
    fun theBalanceOfThePointsPageIs32BoldOnA44HighLine() {
        val style = tealFinancePointsBalanceTextStyle(TealFinanceTypography)

        assertEquals(32.sp, style.fontSize)
        assertEquals(FontWeight.Bold, style.fontWeight)
        assertEquals(44.sp, style.lineHeight)
        assertEquals(44.dp, TEAL_FINANCE_POINTS_BALANCE_LINE)
    }
}
