package com.accountingapp.app.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals

/** The spinners, loading cards and the budget bar of the approved frames (QA round 4, part C). */
class SpinnerStyleTest {
    @Test
    fun everySpinnerKindHasTheBoxAndRingWidthOfItsFrames() {
        assertEquals(32.dp, SpinnerKind.K1.box)
        assertEquals(3.2.dp, SpinnerKind.K1.ringWidth)
        assertEquals(32.dp, SpinnerKind.K2.box)
        assertEquals(2.56.dp, SpinnerKind.K2.ringWidth)
        assertEquals(24.dp, SpinnerKind.K3.box)
        assertEquals(2.64.dp, SpinnerKind.K3.ringWidth)
        assertEquals(24.dp, SpinnerKind.K4.box)
        assertEquals(2.4.dp, SpinnerKind.K4.ringWidth)
        assertEquals(20.dp, SpinnerKind.K5.box)
        assertEquals(2.0.dp, SpinnerKind.K5.ringWidth)
    }

    @Test
    fun onlyTheKindsOfTheFramesWithATrackNodeDrawATrackInTheBorderColourInBothThemes() {
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)
            assertEquals(scheme.outlineVariant, tealFinanceSpinnerTrackColor(scheme, SpinnerKind.K1))
            assertEquals(scheme.outlineVariant, tealFinanceSpinnerTrackColor(scheme, SpinnerKind.K2))
            listOf(SpinnerKind.K3, SpinnerKind.K4, SpinnerKind.K5).forEach { kind ->
                assertEquals(Color.Transparent, tealFinanceSpinnerTrackColor(scheme, kind))
            }
        }
        assertEquals(Color(0xFFD5E3DF), tealFinanceSpinnerTrackColor(tealFinanceColorScheme(dark = false), SpinnerKind.K1))
    }

    @Test
    fun theArcIsTheAccentColourWithFlatEndsAndNoGapToTheTrack() {
        assertEquals(Color(0xFF00796B), tealFinanceSpinnerArcColor(tealFinanceColorScheme(dark = false)))
        assertEquals(StrokeCap.Butt, TEAL_FINANCE_SPINNER_CAP)
        assertEquals(0.dp, TEAL_FINANCE_SPINNER_GAP)
    }

    @Test
    fun theSavingAndLoadingLayersUseTheKindOfTheirFrames() {
        assertEquals(SpinnerKind.K2, TealFinanceBudgetDialogSavingLayer.spinner)
        assertEquals(SpinnerKind.K1, TealFinanceCategoryDialogSavingLayer.spinner)
        assertEquals(SpinnerKind.K1, TealFinanceArchiveDialogSavingLayer.spinner)
        assertEquals(SpinnerKind.K1, TealFinanceDisableDialogSavingLayer.spinner)
        assertEquals(SpinnerKind.K1, TealFinanceCategoryListLoadingLayer.spinner)
        assertEquals(SpinnerKind.K4, TealFinanceRecurringDeleteDialogSavingLayer.spinner)
        assertEquals(SpinnerKind.K4, TealFinanceRecurringListLoadingLayer.spinner)
    }

    @Test
    fun theWhiteCircleSpinnersUseTheKindOfTheirFrames() {
        assertEquals(SpinnerKind.K1, TEAL_FINANCE_BUSY_SPINNER)
        assertEquals(SpinnerKind.K1, TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER)
        assertEquals(SpinnerKind.K3, TEAL_FINANCE_RECORD_BUSY_SPINNER)
        assertEquals(SpinnerKind.K3, TEAL_FINANCE_RECORD_DELETE_DIALOG_SPINNER)
    }

    @Test
    fun thePickFieldSpinnerIs24OnTheRecordFormAnd20OnTheRecurringRuleForm() {
        assertEquals(24.dp, TealFinanceRecordPickSpinner.box)
        assertEquals(2.64.dp, TealFinanceRecordPickSpinner.ringWidth)
        assertEquals(20.dp, TealFinanceRecurringPickSpinner.box)
        assertEquals(2.0.dp, TealFinanceRecurringPickSpinner.ringWidth)
    }

    @Test
    fun theLoadingCardsOfTheAccountScreensAndTheCategoryListAreHigh128WithPadding16AndASpinnerOf32() {
        listOf(TealFinanceLoadingCardStandard, TealFinanceCategoryLoadingCard).forEach { style ->
            assertEquals(128.dp, style.height)
            assertEquals(16.dp, style.padding)
            assertEquals(SpinnerKind.K1, style.spinner)
            assertEquals(21.sp, style.textLineHeight)
        }
    }

    @Test
    fun theLoadingCardsOfTheBudgetPageAreHigh128WithPadding16AndTheSpinnerOfTheBudgetFrames() {
        assertEquals(128.dp, TealFinanceBudgetLoadingCard.height)
        assertEquals(16.dp, TealFinanceBudgetLoadingCard.padding)
        assertEquals(SpinnerKind.K2, TealFinanceBudgetLoadingCard.spinner)
        assertEquals(21.sp, TealFinanceBudgetLoadingCard.textLineHeight)
    }

    @Test
    fun theLoadingCardsOfTheRecurringRulesAreHigh103WithPadding24AndASpinnerOf24() {
        listOf(TealFinanceRecurringListLoadingCard, TealFinanceRecurringFormLoadingCard).forEach { style ->
            assertEquals(103.dp, style.height)
            assertEquals(24.dp, style.padding)
            assertEquals(SpinnerKind.K4, style.spinner)
            assertEquals(21.sp, style.textLineHeight)
            // 1 border + 24 padding above and below the 24 spinner, the 8 gap and the 21 text.
            assertEquals(style.height, 1.dp * 2 + style.padding * 2 + style.spinner.box + TEAL_FINANCE_LOADING_CARD_GAP + 21.dp)
        }
    }

    @Test
    fun theTextOfALoadingCardIs14spRegularInTheMutedColour() {
        val text = tealFinanceLoadingCardTextStyle(TealFinanceTypography, TealFinanceLoadingCardStandard)

        assertEquals(14.sp, text.fontSize)
        assertEquals(androidx.compose.ui.text.font.FontWeight.Normal, text.fontWeight)
        assertEquals(8.dp, TEAL_FINANCE_LOADING_CARD_GAP)
        assertEquals(Color(0xFF5B6B67), tealFinanceSecondaryTextColor(tealFinanceColorScheme(dark = false)))
    }

    @Test
    fun theHomeLoadingTextHasTheAutomaticLineHeightOf17SoTheSpinnerTopIs35Point5() {
        assertEquals(17.sp, TealFinanceHomeLoadingCard.textLineHeight)
        assertEquals(17.sp, tealFinanceLoadingCardTextStyle(TealFinanceTypography, TealFinanceHomeLoadingCard).lineHeight)
        assertEquals(35.5.dp, TealFinanceHomeLoadingCard.spinnerTop())
        assertEquals(33.5.dp, TealFinanceLoadingCardStandard.spinnerTop())
    }

    @Test
    fun theBudgetCardContentIsInsetByTheBorderAndThePaddingSoTheBarTrackIs324WideOnA390Screen() {
        val screen = 390.dp
        val pageMargin = 16.dp
        val card = screen - pageMargin * 2

        assertEquals(358.dp, card)
        assertEquals(17.dp, TEAL_FINANCE_BUDGET_CARD_CONTENT_INSET)
        assertEquals(324.dp, card - TEAL_FINANCE_BUDGET_CARD_CONTENT_INSET * 2)
    }
}
