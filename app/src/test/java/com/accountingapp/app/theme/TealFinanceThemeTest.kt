package com.accountingapp.app.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import com.accountingapp.domain.transaction.TransactionType
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TealFinanceThemeTest {
    @Test
    fun lightColorSchemeUsesLightValuesOfStyleJson() {
        val scheme = tealFinanceColorScheme(dark = false)

        assertEquals(Color(0xFFF4FAF8), scheme.background)
        assertEquals(Color(0xFFFFFFFF), scheme.surface)
        assertEquals(Color(0xFF17201E), scheme.onSurface)
        assertEquals(Color(0xFF5B6B67), scheme.onSurfaceVariant)
        assertEquals(Color(0xFFD5E3DF), scheme.outlineVariant)
        assertEquals(Color(0xFF00796B), scheme.primary)
        assertEquals(Color(0xFFFFFFFF), scheme.onPrimary)
        assertEquals(Color(0xFFC62828), scheme.error)
    }

    @Test
    fun darkColorSchemeUsesDarkValuesOfStyleJson() {
        val scheme = tealFinanceColorScheme(dark = true)

        assertEquals(Color(0xFF0F1514), scheme.background)
        assertEquals(Color(0xFF18211F), scheme.surface)
        assertEquals(Color(0xFFE3ECEA), scheme.onSurface)
        assertEquals(Color(0xFF9DB0AB), scheme.onSurfaceVariant)
        assertEquals(Color(0xFF2C3A37), scheme.outlineVariant)
        assertEquals(Color(0xFF4FD8C4), scheme.primary)
        assertEquals(Color(0xFF00382F), scheme.onPrimary)
        assertEquals(Color(0xFFFF8A80), scheme.error)
    }

    @Test
    fun surfaceContainersMatchSurfaceSoCardsAndBarsUseTheThemeSurface() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)

            assertEquals(scheme.surface, scheme.surfaceContainer)
            assertEquals(scheme.surface, scheme.surfaceContainerHigh)
            assertEquals(scheme.surface, scheme.surfaceContainerLow)
        }
    }

    @Test
    fun extraColorsHoldSuccessAndWarningOfEachTheme() {
        assertEquals(Color(0xFF2E7D32), tealFinanceExtraColors(dark = false).success)
        assertEquals(Color(0xFFB26A00), tealFinanceExtraColors(dark = false).warning)
        assertEquals(Color(0xFF81C784), tealFinanceExtraColors(dark = true).success)
        assertEquals(Color(0xFFFFB74D), tealFinanceExtraColors(dark = true).warning)
    }

    @Test
    fun cardsAndDialogsHaveRadius16() {
        val round = RoundedCornerShape(16.dp)

        assertEquals(round, TealFinanceShapes.medium)
        assertEquals(round, TealFinanceShapes.large)
        assertEquals(round, TealFinanceShapes.extraLarge)
    }

    @Test
    fun bodyTextIs16spWithLineHeight1Point5AndSystemFont() {
        val body = TealFinanceTypography.bodyLarge

        assertEquals(16.sp, body.fontSize)
        assertEquals(24.sp, body.lineHeight)
        assertEquals(FontFamily.Default, body.fontFamily)
    }

    @Test
    fun mainAmountStyleIsBoldAndLargerThanEveryOtherTextStyle() {
        val t = TealFinanceTypography
        val amount = t.headlineMedium

        assertEquals(FontWeight.Bold, amount.fontWeight)
        val others = listOf(t.titleLarge, t.titleMedium, t.bodyLarge, t.bodyMedium, t.bodySmall, t.labelLarge)
        others.forEach { assertTrue(amount.fontSize.value > it.fontSize.value) }
    }

    @Test
    fun secondaryTextUsesMutedColorOfEachTheme() {
        assertEquals(Color(0xFF5B6B67), tealFinanceSecondaryTextColor(tealFinanceColorScheme(dark = false)))
        assertEquals(Color(0xFF9DB0AB), tealFinanceSecondaryTextColor(tealFinanceColorScheme(dark = true)))
    }

    @Test
    fun unfocusedFieldOutlineUsesBorderColorOfEachTheme() {
        assertEquals(Color(0xFFD5E3DF), tealFinanceFieldOutlineColor(tealFinanceColorScheme(dark = false)))
        assertEquals(Color(0xFF2C3A37), tealFinanceFieldOutlineColor(tealFinanceColorScheme(dark = true)))
    }

    @Test
    fun dialogBodyTextUsesPrimaryTextColorOfEachTheme() {
        assertEquals(Color(0xFF17201E), tealFinanceDialogBodyColor(tealFinanceColorScheme(dark = false)))
        assertEquals(Color(0xFFE3ECEA), tealFinanceDialogBodyColor(tealFinanceColorScheme(dark = true)))
    }

    @Test
    fun expenseAmountsUseDangerAndIncomeAmountsUseSuccessOfEachTheme() {
        for ((dark, danger, success) in listOf(
            Triple(false, Color(0xFFC62828), Color(0xFF2E7D32)),
            Triple(true, Color(0xFFFF8A80), Color(0xFF81C784)),
        )) {
            val scheme = tealFinanceColorScheme(dark)
            val extra = tealFinanceExtraColors(dark)

            assertEquals(danger, tealFinanceAmountColor(TransactionType.EXPENSE, scheme, extra))
            assertEquals(success, tealFinanceAmountColor(TransactionType.INCOME, scheme, extra))
            assertEquals(scheme.onSurface, tealFinanceAmountColor(TransactionType.TRANSFER, scheme, extra))
        }
    }
}
