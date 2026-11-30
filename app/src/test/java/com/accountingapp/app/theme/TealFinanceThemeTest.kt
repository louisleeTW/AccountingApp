package com.accountingapp.app.theme

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.contentColorFor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.DIALOG_DIM_AMOUNT
import com.accountingapp.presentation.SnackbarStyle
import com.accountingapp.presentation.OpenDialogs
import com.accountingapp.presentation.dialogWindowDimAmount
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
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
    fun noOptionHintUsesMutedColorOfEachTheme() {
        assertEquals(Color(0xFF5B6B67), tealFinanceHintTextColor(tealFinanceColorScheme(dark = false)))
        assertEquals(Color(0xFF9DB0AB), tealFinanceHintTextColor(tealFinanceColorScheme(dark = true)))
    }

    @Test
    fun scrimOfALoadingOverlayIsBlackAtAlpha032InBothThemes() {
        assertEquals(0.32f, TEAL_FINANCE_SCRIM_ALPHA)
        listOf(false, true).forEach { dark ->
            val scrim = tealFinanceScrimColor(tealFinanceColorScheme(dark))
            assertEquals(Color.Black.copy(alpha = 0.32f), scrim)
        }
    }

    @Test
    fun unfocusedFieldOutlineUsesBorderColorOfEachTheme() {
        assertEquals(Color(0xFFD5E3DF), tealFinanceFieldOutlineColor(tealFinanceColorScheme(dark = false)))
        assertEquals(Color(0xFF2C3A37), tealFinanceFieldOutlineColor(tealFinanceColorScheme(dark = true)))
    }

    @Test
    fun dialogBodyTextUsesTheMutedColorOfEachTheme() {
        assertEquals(Color(0xFF5B6B67), tealFinanceDialogBodyColor(tealFinanceColorScheme(dark = false)))
        assertEquals(Color(0xFF9DB0AB), tealFinanceDialogBodyColor(tealFinanceColorScheme(dark = true)))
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

    @Test
    fun surfaceAndBackgroundContentColorIsPrimaryTextColorOfEachTheme() {
        for ((dark, text) in listOf(false to Color(0xFF17201E), true to Color(0xFFE3ECEA))) {
            val scheme = tealFinanceColorScheme(dark)

            assertEquals(text, scheme.contentColorFor(scheme.surface))
            assertEquals(text, scheme.contentColorFor(scheme.background))
            assertEquals(text, scheme.contentColorFor(scheme.surfaceContainer))
            assertEquals(text, scheme.contentColorFor(scheme.surfaceContainerLow))
            assertEquals(text, scheme.contentColorFor(scheme.surfaceContainerHigh))
            assertEquals(text, scheme.contentColorFor(scheme.surfaceContainerHighest))
        }
    }

    @Test
    fun noBackgroundRoleOfTheSchemeGetsDangerColoredContent() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val backgrounds = listOf(
                scheme.surface, scheme.background, scheme.surfaceVariant, scheme.surfaceContainerLowest,
                scheme.surfaceContainerLow, scheme.surfaceContainer, scheme.surfaceContainerHigh,
                scheme.surfaceContainerHighest, scheme.primaryContainer, scheme.secondaryContainer,
                scheme.inverseSurface,
            )

            backgrounds.forEach { assertTrue(scheme.contentColorFor(it) != scheme.error) }
        }
    }

    @Test
    fun errorContainerContentColorIsTheOnErrorColorSoItNeverShowsDangerOnItself() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)

            assertEquals(scheme.onError, scheme.contentColorFor(scheme.errorContainer))
            assertEquals(scheme.onError, scheme.onErrorContainer)
        }
    }

    @Test
    fun everyContainerRoleSharingAValueWithAnEarlierRoleKeepsItsOwnContentColor() {
        for (dark in listOf(false, true)) {
            val scheme = tealFinanceColorScheme(dark)
            val pairs = listOf(
                scheme.primaryContainer to scheme.onPrimaryContainer,
                scheme.secondaryContainer to scheme.onSecondaryContainer,
                scheme.errorContainer to scheme.onErrorContainer,
                scheme.surfaceContainerLowest to scheme.onSurface,
                scheme.surfaceContainerLow to scheme.onSurface,
                scheme.surfaceContainer to scheme.onSurface,
                scheme.surfaceContainerHigh to scheme.onSurface,
                scheme.surfaceContainerHighest to scheme.onSurface,
                scheme.surface to scheme.onSurface,
                scheme.background to scheme.onBackground,
                scheme.inverseSurface to scheme.inverseOnSurface,
            )

            pairs.forEach { (container, content) -> assertEquals(content, scheme.contentColorFor(container)) }
        }
    }

    // Form and dialog drawing values of the stage-2 frames (QA round 3)

    @Test
    fun calendarIconAndDropdownArrowUseTheMutedColorOfEachTheme() {
        assertEquals(Color(0xFF5B6B67), tealFinanceFieldIconColor(tealFinanceColorScheme(dark = false)))
        assertEquals(Color(0xFF9DB0AB), tealFinanceFieldIconColor(tealFinanceColorScheme(dark = true)))
    }

    @Test
    fun theAccountFormScrimIsBlackAt040AndTheRecordFormScrimStaysAt032() {
        assertEquals(0.40f, TEAL_FINANCE_ACCOUNT_SCRIM_ALPHA)
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)

            assertEquals(Color.Black.copy(alpha = 0.40f), tealFinanceAccountFormScrimColor(scheme))
            assertEquals(Color.Black.copy(alpha = 0.32f), tealFinanceScrimColor(scheme))
        }
    }

    @Test
    fun theSpinnerOfTheSavingMaskIs32dpAndTheRecordFormMaskDraws24dp() {
        assertEquals(32.dp, TEAL_FINANCE_ACCOUNT_FORM_BUSY_SPINNER.box)
        assertEquals(24.dp, TEAL_FINANCE_RECORD_BUSY_SPINNER.box)
    }

    @Test
    fun theDisabledTypeRowIsHalfStrongInTheAccountAndRecurringFormsAndSixTenthsInTheRecordForm() {
        assertEquals(0.5f, TEAL_FINANCE_DISABLED_ROW_ALPHA)
        assertEquals(0.6f, TEAL_FINANCE_RECORD_DISABLED_ROW_ALPHA)
    }

    @Test
    fun theDisabledRadioOfTheAccountEditFormIsMutedForCircleAndLabelInEachTheme() {
        assertEquals(Color(0xFF5B6B67), tealFinanceDisabledRadioColor(tealFinanceColorScheme(dark = false)))
        assertEquals(Color(0xFF9DB0AB), tealFinanceDisabledRadioColor(tealFinanceColorScheme(dark = true)))
    }

    @Test
    fun theDisabledSaveOfTheAccountRecordBudgetAndCategoryFormsIsTextColorAt012WithTextAt038() {
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)

            val colors = tealFinanceDisabledSaveColors(scheme, DisabledSaveStyle.STANDARD)

            assertEquals(scheme.onSurface.copy(alpha = 0.12f), colors.container)
            assertEquals(scheme.onSurface.copy(alpha = 0.38f), colors.content)
        }
        assertEquals(Color(0xFF17201E).copy(alpha = 0.12f), tealFinanceDisabledSaveColors(tealFinanceColorScheme(dark = false), DisabledSaveStyle.STANDARD).container)
    }

    @Test
    fun theDisabledSaveOfTheRecurringRuleFormIsTheBorderFillWithSolidMutedText() {
        val light = tealFinanceDisabledSaveColors(tealFinanceColorScheme(dark = false), DisabledSaveStyle.MUTED)
        val dark = tealFinanceDisabledSaveColors(tealFinanceColorScheme(dark = true), DisabledSaveStyle.MUTED)

        assertEquals(Color(0xFFD5E3DF), light.container)
        assertEquals(Color(0xFF5B6B67), light.content)
        assertEquals(Color(0xFF2C3A37), dark.container)
        assertEquals(Color(0xFF9DB0AB), dark.content)
    }

    @Test
    fun theSavingLayerOfTheBudgetDialogIsSurfaceAt094WithA32dpSpinner() {
        val style = TealFinanceBudgetDialogSavingLayer

        assertEquals(0.94f, style.alpha)
        assertEquals(32.dp, style.spinnerSize)
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)
            assertEquals(scheme.surface.copy(alpha = 0.94f), tealFinanceDialogSavingScrim(scheme, style))
        }
        assertEquals(Color(0xFFFFFFFF).copy(alpha = 0.94f), tealFinanceDialogSavingScrim(tealFinanceColorScheme(dark = false), style))
    }

    @Test
    fun theSavingLayerOfTheCancelReconciliationDialogIsTheOpaqueSurfaceColourWithTheSpinnerK1() {
        val style = savingLayerOf(LayerKind.ReconciliationDialog)

        assertSame(TealFinanceReconciliationDialogSavingLayer, style)
        assertEquals(1f, style.alpha)
        assertEquals(SpinnerKind.K1, style.spinner)
        assertEquals(false, style.black)
        assertEquals(false, style.circle)
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)
            assertEquals(scheme.surface, tealFinanceDialogSavingScrim(scheme, style), "an opaque surface colour, dark=$dark")
            assertEquals(1f, tealFinanceDialogSavingScrim(scheme, style).alpha)
        }
        assertEquals(Color(0xFFFFFFFF), tealFinanceDialogSavingScrim(tealFinanceColorScheme(dark = false), style))
    }

    @Test
    fun theSavingTextOfTheBudgetDialogIs14sp() {
        assertEquals(14.sp, tealFinanceDialogSavingLabelStyle(TealFinanceTypography).fontSize)
    }

    @Test
    fun theSavingLayerOfTheCategoryDialogsIsSurfaceAt096WithA32dpSpinner() {
        val style = TealFinanceCategoryDialogSavingLayer

        assertEquals(0.96f, style.alpha)
        assertEquals(32.dp, style.spinnerSize)
        assertEquals(Color(0xFFFFFFFF).copy(alpha = 0.96f), tealFinanceDialogSavingScrim(tealFinanceColorScheme(dark = false), style))
    }

    @Test
    fun everyDialogDimsThePageBehindItBy040() {
        assertEquals(0.40f, TEAL_FINANCE_DIALOG_DIM_AMOUNT)
    }

    @Test
    fun theLinkOfTheRecordFormHintIs14spMediumAndTheRecurringFormLinkIs12spRegular() {
        val record = tealFinanceHintLinkStyle(TealFinanceTypography, emphasized = true)
        val recurring = tealFinanceHintLinkStyle(TealFinanceTypography, emphasized = false)

        assertEquals(14.sp, record.fontSize)
        assertEquals(FontWeight.Medium, record.fontWeight)
        assertEquals(12.sp, recurring.fontSize)
        assertEquals(FontWeight.Normal, recurring.fontWeight)
    }

    @Test
    fun theLabelOfAFieldIsMutedAndTheFocusedLabelOfADialogFieldIsTheAccentColor() {
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)

            assertEquals(scheme.onSurfaceVariant, tealFinanceFieldLabelColor(scheme, hasError = false, focused = false, accentWhenFocused = true))
            assertEquals(scheme.primary, tealFinanceFieldLabelColor(scheme, hasError = false, focused = true, accentWhenFocused = true))
            assertEquals(scheme.onSurfaceVariant, tealFinanceFieldLabelColor(scheme, hasError = false, focused = true, accentWhenFocused = false))
            assertEquals(scheme.error, tealFinanceFieldLabelColor(scheme, hasError = true, focused = true, accentWhenFocused = true))
            assertEquals(scheme.error, tealFinanceFieldLabelColor(scheme, hasError = true, focused = false, accentWhenFocused = false))
        }
        assertEquals(Color(0xFF00796B), tealFinanceFieldLabelColor(tealFinanceColorScheme(dark = false), hasError = false, focused = true, accentWhenFocused = true))
    }

    // Overlays: bottom sheets, dialogs, loading layers (QA round 4, part A)

    @Test
    fun theBottomSheetScrimIsBlackAt040InBothThemes() {
        assertEquals(0.40f, TEAL_FINANCE_OVERLAY_SCRIM_ALPHA)
        listOf(false, true).forEach { dark ->
            assertEquals(Color.Black.copy(alpha = 0.40f), tealFinanceSheetScrimColor(tealFinanceColorScheme(dark)))
        }
    }

    @Test
    fun theSheetDragHandleIsTheBorderColorOfEachThemeAndIs32By4WithRadius2() {
        assertEquals(Color(0xFFD5E3DF), tealFinanceSheetHandleColor(tealFinanceColorScheme(dark = false)))
        assertEquals(Color(0xFF2C3A37), tealFinanceSheetHandleColor(tealFinanceColorScheme(dark = true)))
        assertEquals(32.dp, TEAL_FINANCE_SHEET_HANDLE_WIDTH)
        assertEquals(4.dp, TEAL_FINANCE_SHEET_HANDLE_HEIGHT)
        assertEquals(2.dp, TEAL_FINANCE_SHEET_HANDLE_RADIUS)
    }

    @Test
    fun theSheetHasTopCorners28AndSquareBottomCorners() {
        assertEquals(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp, bottomEnd = 0.dp, bottomStart = 0.dp), TealFinanceSheetShape)
    }

    @Test
    fun theSheetHandleSitsAt16AndTheTitleAt32BelowTheSheetTop() {
        assertEquals(16.dp, TEAL_FINANCE_SHEET_HANDLE_TOP)
        assertEquals(32.dp, TEAL_FINANCE_SHEET_TITLE_TOP)
        assertEquals(
            TEAL_FINANCE_SHEET_TITLE_TOP,
            TEAL_FINANCE_SHEET_HANDLE_TOP + TEAL_FINANCE_SHEET_HANDLE_HEIGHT + TEAL_FINANCE_SHEET_TITLE_GAP_BELOW_HANDLE,
        )
    }

    @Test
    fun anOptionRowOfASheetIs56HighWith16spTextAndTheSelectedOptionIsMedium() {
        val plain = tealFinanceSheetOptionTextStyle(TealFinanceTypography, selected = false)
        val selected = tealFinanceSheetOptionTextStyle(TealFinanceTypography, selected = true)

        assertEquals(56.dp, TEAL_FINANCE_SHEET_OPTION_HEIGHT)
        assertEquals(16.sp, plain.fontSize)
        assertEquals(FontWeight.Normal, plain.fontWeight)
        assertEquals(16.sp, selected.fontSize)
        assertEquals(FontWeight.Medium, selected.fontWeight)
    }

    @Test
    fun theTitleOfEveryDialogAndOfTheSheetIs20Medium() {
        val title = tealFinanceOverlayTitleStyle(TealFinanceTypography)

        assertEquals(20.sp, title.fontSize)
        assertEquals(FontWeight.Medium, title.fontWeight)
        assertEquals(22.sp, TealFinanceTypography.titleLarge.fontSize)
    }

    @Test
    fun theLoadingLayerOfTheAccountListIsBlackAt040OverACircleWithA32dpSpinner() {
        assertEquals(32.dp, TEAL_FINANCE_ACCOUNT_LIST_BUSY_SPINNER.box)
        assertEquals(Color.Black.copy(alpha = 0.40f), tealFinanceOverlayScrimColor(tealFinanceColorScheme(dark = false)))
    }

    @Test
    fun theLoadingLayersOfTheCategoryAndRecurringListsFollowTheirOwnFrames() {
        val scheme = tealFinanceColorScheme(dark = false)

        assertEquals(Color(0xFFFFFFFF).copy(alpha = 0.96f), tealFinanceDialogSavingScrim(scheme, TealFinanceCategoryListLoadingLayer))
        assertEquals(32.dp, TealFinanceCategoryListLoadingLayer.spinnerSize)
        assertEquals(SpinnerKind.K1, TealFinanceCategoryListLoadingLayer.spinner)
        assertEquals(Color(0xFFFFFFFF).copy(alpha = 0.70f), tealFinanceDialogSavingScrim(scheme, TealFinanceRecurringListLoadingLayer))
        assertEquals(24.dp, TealFinanceRecurringListLoadingLayer.spinnerSize)
        assertEquals(SpinnerKind.K4, TealFinanceRecurringListLoadingLayer.spinner)
    }

    @Test
    fun theSavingLayersOfTheArchiveDisableAndRecurringDeleteDialogsFollowTheirFrames() {
        assertEquals(0.92f, TealFinanceArchiveDialogSavingLayer.alpha)
        assertEquals(32.dp, TealFinanceArchiveDialogSavingLayer.spinnerSize)
        assertEquals(0.96f, TealFinanceDisableDialogSavingLayer.alpha)
        assertEquals(32.dp, TealFinanceDisableDialogSavingLayer.spinnerSize)
        assertEquals(0.70f, TealFinanceRecurringDeleteDialogSavingLayer.alpha)
        assertEquals(24.dp, TealFinanceRecurringDeleteDialogSavingLayer.spinnerSize)
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)
            assertEquals(scheme.surface.copy(alpha = 0.92f), tealFinanceDialogSavingScrim(scheme, TealFinanceArchiveDialogSavingLayer))
        }
    }

    @Test
    fun theSavingLayerOfTheDeleteRecordDialogIsBlackAt040WithA24dpSpinner() {
        assertEquals(24.dp, TEAL_FINANCE_RECORD_DELETE_DIALOG_SPINNER.box)
        assertEquals(Color.Black.copy(alpha = 0.40f), tealFinanceOverlayScrimColor(tealFinanceColorScheme(dark = true)))
    }

    @Test
    fun theButtonsOfAnIdleDialogUseTheAccentColorsInEveryStyle() {
        val scheme = tealFinanceColorScheme(dark = false)

        BusyDialogButtonStyle.values().forEach { style ->
            val colors = tealFinanceDialogButtonColors(scheme, busy = false, style = style)

            assertEquals(Color.Transparent, colors.cancelContainer)
            assertEquals(scheme.primary, colors.cancelContent)
            assertEquals(scheme.primary, colors.confirmContainer)
            assertEquals(scheme.onPrimary, colors.confirmContent)
            assertEquals(1f, colors.alpha)
        }
    }

    @Test
    fun theArchiveDialogButtonsWhileTheWriteRunsAreTextColorAt012WithLabelAt038() {
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)

            val colors = tealFinanceDialogButtonColors(scheme, busy = true, style = BusyDialogButtonStyle.DISABLED_FILL)

            assertEquals(scheme.onSurface.copy(alpha = 0.12f), colors.cancelContainer)
            assertEquals(scheme.onSurface.copy(alpha = 0.38f), colors.cancelContent)
            assertEquals(scheme.onSurface.copy(alpha = 0.12f), colors.confirmContainer)
            assertEquals(scheme.onSurface.copy(alpha = 0.38f), colors.confirmContent)
            assertEquals(1f, colors.alpha)
        }
    }

    @Test
    fun theDeleteRecordDialogButtonsWhileTheWriteRunsKeepTheNormalColoursAtOpacity04() {
        val scheme = tealFinanceColorScheme(dark = false)

        val colors = tealFinanceDialogButtonColors(scheme, busy = true, style = BusyDialogButtonStyle.DIMMED)

        assertEquals(scheme.primary, colors.cancelContent)
        assertEquals(scheme.primary, colors.confirmContainer)
        assertEquals(scheme.onPrimary, colors.confirmContent)
        assertEquals(0.4f, colors.alpha)
    }

    @Test
    fun theRecurringDeleteDialogButtonsWhileTheWriteRunsAreMutedWithTheBorderFill() {
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)

            val colors = tealFinanceDialogButtonColors(scheme, busy = true, style = BusyDialogButtonStyle.MUTED)

            assertEquals(Color.Transparent, colors.cancelContainer)
            assertEquals(scheme.onSurfaceVariant, colors.cancelContent)
            assertEquals(scheme.outlineVariant, colors.confirmContainer)
            assertEquals(scheme.onSurfaceVariant, colors.confirmContent)
            assertEquals(1f, colors.alpha)
        }
        assertEquals(Color(0xFFD5E3DF), tealFinanceDialogButtonColors(tealFinanceColorScheme(dark = false), true, BusyDialogButtonStyle.MUTED).confirmContainer)
    }

    @Test
    fun theDisableDialogButtonsWhileTheWriteRunsKeepTheNormalColoursAtFullOpacity() {
        val scheme = tealFinanceColorScheme(dark = false)

        val colors = tealFinanceDialogButtonColors(scheme, busy = true, style = BusyDialogButtonStyle.NORMAL)

        assertEquals(scheme.primary, colors.cancelContent)
        assertEquals(scheme.primary, colors.confirmContainer)
        assertEquals(scheme.onPrimary, colors.confirmContent)
        assertEquals(1f, colors.alpha)
    }

    @Test
    fun aLineOfTheMinimumBalanceDialogIsFilledWithTheWarningColorAt012InEachTheme() {
        listOf(false, true).forEach { dark ->
            val warning = tealFinanceExtraColors(dark).warning

            assertEquals(warning.copy(alpha = 0.12f), tealFinanceMinimumBalanceEntryFill(warning))
        }
        assertEquals(Color(0xFFB26A00).copy(alpha = 0.12f), tealFinanceMinimumBalanceEntryFill(tealFinanceExtraColors(dark = false).warning))
    }

    @Test
    fun theTextOfAMinimumBalanceLineIs14MediumWithAGapOf12() {
        val style = tealFinanceMinimumBalanceEntryTextStyle(TealFinanceTypography)

        assertEquals(14.sp, style.fontSize)
        assertEquals(FontWeight.Medium, style.fontWeight)
        assertEquals(12.dp, TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_GAP)
    }

    // Snackbars, dialog dim and message bars (QA round 4, part B)

    @Test
    fun theSnackbarHasNoShadow() {
        assertEquals(0.dp, TEAL_FINANCE_SNACKBAR_SHADOW)
    }

    @Test
    fun theSnackbarIs16WideInsideThe16SideMarginWithPadding14And16AndAMinimumHeightOf48() {
        assertEquals(16.dp, TEAL_FINANCE_SNACKBAR_PADDING_HORIZONTAL)
        assertEquals(14.dp, TEAL_FINANCE_SNACKBAR_PADDING_VERTICAL)
        assertEquals(48.dp, TEAL_FINANCE_SNACKBAR_MIN_HEIGHT)
        assertEquals(16.dp, TEAL_FINANCE_SNACKBAR_SIDE_MARGIN)
    }

    @Test
    fun theSnackbarFillIsTheInverseSurfaceOfEachTheme() {
        assertEquals(Color(0xFF17201E), tealFinanceSnackbarContainerColor(tealFinanceColorScheme(dark = false)))
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)

            assertEquals(scheme.inverseSurface, tealFinanceSnackbarContainerColor(scheme))
        }
    }

    @Test
    fun theSnackbarOfEveryScreenButTheRecurringOnesHasRadius12AndTheInverseOnSurfaceText() {
        assertEquals(RoundedCornerShape(12.dp), tealFinanceSnackbarShape(SnackbarStyle.STANDARD))
        assertEquals(Color(0xFFF4FAF8), tealFinanceSnackbarContentColor(tealFinanceColorScheme(dark = false), SnackbarStyle.STANDARD))
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)

            assertEquals(scheme.inverseOnSurface, tealFinanceSnackbarContentColor(scheme, SnackbarStyle.STANDARD))
        }
    }

    @Test
    fun theSnackbarOfTheRecurringRuleListAndFormHasRadius8AndWhiteTextInTheLightTheme() {
        assertEquals(RoundedCornerShape(8.dp), tealFinanceSnackbarShape(SnackbarStyle.RECURRING))
        assertEquals(Color(0xFFFFFFFF), tealFinanceSnackbarContentColor(tealFinanceColorScheme(dark = false), SnackbarStyle.RECURRING))
    }

    @Test
    fun theRecurringSnackbarTextStaysReadableOnTheInverseFillInTheDarkTheme() {
        val dark = tealFinanceColorScheme(dark = true)

        assertEquals(dark.surface, tealFinanceSnackbarContentColor(dark, SnackbarStyle.RECURRING))
        assertTrue(dark.surface != tealFinanceSnackbarContainerColor(dark))
    }

    @Test
    fun theDimBehindADialogIsTheWindowDimOfTheTopDialogAt040() {
        // Scrim nodes of the dialog frames (24:709 ...): black at 0.40 over the whole screen. The platform window dim is black in both themes.
        assertEquals(TEAL_FINANCE_DIALOG_DIM_AMOUNT, dialogWindowDimAmount(OpenDialogs.NONE.afterOpen(1), 1))
    }

    @Test
    fun theDimAmountOfADialogIsOneConstantThatTheOverlayAndAccountScrimsShare() {
        assertEquals(0.40f, DIALOG_DIM_AMOUNT)
        assertEquals(DIALOG_DIM_AMOUNT, TEAL_FINANCE_DIALOG_DIM_AMOUNT)
        assertEquals(DIALOG_DIM_AMOUNT, TEAL_FINANCE_OVERLAY_SCRIM_ALPHA)
        assertEquals(DIALOG_DIM_AMOUNT, TEAL_FINANCE_ACCOUNT_SCRIM_ALPHA)
    }

    @Test
    fun eachDialogDrawsTheBusyButtonStyleOfItsOwnFrame() {
        assertEquals(BusyDialogButtonStyle.DISABLED_FILL, busyButtonStyle(DialogKind.ArchiveAccount))
        assertEquals(BusyDialogButtonStyle.DIMMED, busyButtonStyle(DialogKind.DeleteRecord))
        assertEquals(BusyDialogButtonStyle.MUTED, busyButtonStyle(DialogKind.DeleteRecurringRule))
        assertEquals(BusyDialogButtonStyle.NORMAL, busyButtonStyle(DialogKind.DisableCategory))
        assertEquals(BusyDialogButtonStyle.NORMAL, busyButtonStyle(DialogKind.InputDialog))
        assertEquals(BusyDialogButtonStyle.NORMAL, busyButtonStyle(DialogKind.DiscardChanges))
    }

    @Test
    fun theAccountListLoadingLayerIsBlackAt040OverACircleWithK1() {
        val style = savingLayerOf(LayerKind.AccountList)
        val scheme = tealFinanceColorScheme(dark = false)

        assertEquals(0.40f, style.alpha)
        assertEquals(SpinnerKind.K1, style.spinner)
        assertTrue(style.black)
        assertTrue(style.circle)
        assertEquals(Color.Black.copy(alpha = 0.40f), tealFinanceDialogSavingScrim(scheme, style))
    }

    @Test
    fun theCategoryListLoadingLayerIsSurfaceAt096WithK1AndNoCircle() {
        val style = savingLayerOf(LayerKind.CategoryList)

        assertEquals(0.96f, style.alpha)
        assertEquals(SpinnerKind.K1, style.spinner)
        assertEquals(false, style.black)
        assertEquals(false, style.circle)
    }

    @Test
    fun theRecurringListLoadingLayerIsSurfaceAt070WithK4AndNoCircle() {
        val style = savingLayerOf(LayerKind.RecurringList)

        assertEquals(0.70f, style.alpha)
        assertEquals(SpinnerKind.K4, style.spinner)
        assertEquals(false, style.black)
        assertEquals(false, style.circle)
    }

    @Test
    fun theSavingLayersOfTheDialogsAreTheOnesOfTheirFrames() {
        assertEquals(0.92f, savingLayerOf(LayerKind.ArchiveDialog).alpha)
        assertEquals(SpinnerKind.K1, savingLayerOf(LayerKind.ArchiveDialog).spinner)
        assertEquals(0.96f, savingLayerOf(LayerKind.DisableDialog).alpha)
        assertEquals(SpinnerKind.K1, savingLayerOf(LayerKind.DisableDialog).spinner)
        assertEquals(0.70f, savingLayerOf(LayerKind.RecurringDeleteDialog).alpha)
        assertEquals(SpinnerKind.K4, savingLayerOf(LayerKind.RecurringDeleteDialog).spinner)
        assertEquals(0.94f, savingLayerOf(LayerKind.BudgetDialog).alpha)
        assertEquals(SpinnerKind.K2, savingLayerOf(LayerKind.BudgetDialog).spinner)
        assertEquals(0.96f, savingLayerOf(LayerKind.CategoryDialog).alpha)
        assertEquals(SpinnerKind.K1, savingLayerOf(LayerKind.CategoryDialog).spinner)
    }

    @Test
    fun theSavingLayerOfTheDeleteRecordDialogIsBlackAt040OverACircleWithK3() {
        val style = savingLayerOf(LayerKind.DeleteRecordDialog)

        assertEquals(0.40f, style.alpha)
        assertEquals(SpinnerKind.K3, style.spinner)
        assertTrue(style.black)
        assertTrue(style.circle)
    }

    @Test
    fun onlyTheAccountListAndTheDeleteRecordDialogDrawACircleAndOnlyThoseTwoAreBlack() {
        val circles = LayerKind.values().filter { savingLayerOf(it).circle }
        val blacks = LayerKind.values().filter { savingLayerOf(it).black }

        assertEquals(listOf(LayerKind.AccountList, LayerKind.DeleteRecordDialog), circles)
        assertEquals(circles, blacks)
    }

    @Test
    fun aMessageBarKeepsAnEndPaddingOf8WithOrWithoutAnActionAndItsActionHasPadding16AndHeight40() {
        assertEquals(8.dp, TEAL_FINANCE_MESSAGE_BAR_END_PADDING)
        assertEquals(16.dp, TEAL_FINANCE_MESSAGE_BAR_ACTION_HORIZONTAL_PADDING)
        assertEquals(40.dp, TEAL_FINANCE_MESSAGE_BAR_ACTION_HEIGHT)
    }

    // Outlined buttons (QA round 4, part D)

    @Test
    fun theLabelOfAnOutlinedButtonIsTheAccentColorInEachThemeAndNotTheMutedColorOfMaterial() {
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)

            assertEquals(scheme.primary, tealFinanceOutlinedButtonLabelColor(scheme))
            assertTrue(tealFinanceOutlinedButtonLabelColor(scheme) != scheme.onSurfaceVariant)
        }
        assertEquals(Color(0xFF00796B), tealFinanceOutlinedButtonLabelColor(tealFinanceColorScheme(dark = false)))
        assertEquals(Color(0xFF4FD8C4), tealFinanceOutlinedButtonLabelColor(tealFinanceColorScheme(dark = true)))
    }

    @Test
    fun theLabelOfADangerOutlinedButtonIsTheDangerColorInEachTheme() {
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)

            assertEquals(scheme.error, tealFinanceOutlinedButtonLabelColor(scheme, danger = true))
        }
    }

    // Layout values of the frames (QA round 4, part E1). Frame node ids are in the comments of the constants.

    @Test
    fun drawnControlSizesRemovesTheMaterialMinimumOf48FromTheLayout() {
        val provided = drawnControlSizeProvider()

        assertSame(LocalMinimumInteractiveComponentSize, provided.compositionLocal)
        assertEquals(40.dp, provided.value)
    }

    @Test
    fun theDrawnPartOfAButtonAnIconButtonAndAToggleIs40HighWhereverAScreenReadsTheConstant() {
        assertEquals(40.dp, TEAL_FINANCE_CONTROL_HEIGHT)
        assertEquals(TEAL_FINANCE_CONTROL_HEIGHT, TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT)
        assertEquals(TEAL_FINANCE_CONTROL_HEIGHT, TEAL_FINANCE_DIALOG_BUTTON_HEIGHT)
        assertEquals(TEAL_FINANCE_CONTROL_HEIGHT, TEAL_FINANCE_FORM_BUTTON_ROW_HEIGHT)
    }

    @Test
    fun lineBoxIsAtLeastTheLineHeightHighAndCentresTheTextWhileExactLineBoxIsExactlyThatHigh() {
        assertEquals(Modifier.heightIn(min = 24.dp).wrapContentHeight(Alignment.CenterVertically), Modifier.lineBox(24.dp))
        assertEquals(
            Modifier.height(17.dp).wrapContentHeight(Alignment.CenterVertically, unbounded = true),
            Modifier.exactLineBox(17.dp),
        )
        assertTrue(Modifier.lineBox(24.dp) != Modifier.lineBox(21.dp))
        assertTrue(Modifier.lineBox(24.dp) != Modifier.exactLineBox(24.dp))
    }

    @Test
    fun theFirstCardOfTheAccountListStartsAt124BelowTheTopOfThePageTitleRow() {
        // The title row of PageTopBar and the content padding of the account list read these two constants.
        assertEquals(56.dp, TEAL_FINANCE_PAGE_TITLE_ROW_HEIGHT)
        assertEquals(16.dp, TEAL_FINANCE_LIST_PAGE_PADDING)
        assertEquals(
            124.dp,
            TEAL_FINANCE_PAGE_TITLE_ROW_HEIGHT + TEAL_FINANCE_LIST_PAGE_PADDING + TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT + TEAL_FINANCE_LIST_GAP,
        )
    }

    @Test
    fun theButtonRowOfAFormEnds16AboveThePageBottom() {
        assertEquals(16.dp, TEAL_FINANCE_FORM_BUTTON_ROW_PADDING)
        assertEquals(72.dp, TEAL_FINANCE_FORM_BUTTON_ROW_HEIGHT + TEAL_FINANCE_FORM_BUTTON_ROW_PADDING * 2)
    }

    @Test
    fun aFieldBoxIs60HighAndAFieldBoxWithAnErrorIs62HighWithItsTextGroupOnePointLower() {
        // The layout object that FormField reads.
        val layout = TEAL_FINANCE_FORM_FIELD_LAYOUT

        assertEquals(9.dp, layout.textInset(hasError = false))
        assertEquals(10.dp, layout.textInset(hasError = true))
        assertEquals(60.dp, layout.boxHeight(hasError = false))
        assertEquals(62.dp, layout.boxHeight(hasError = true))
    }

    @Test
    fun aFieldWithItsMessageLineIs82HighAndWithAnErrorIs84High() {
        val layout = TEAL_FINANCE_FORM_FIELD_LAYOUT

        assertEquals(82.dp, layout.boxHeight(false) + TEAL_FINANCE_FIELD_MESSAGE_GAP + TEAL_FINANCE_FIELD_MESSAGE_LINE)
        assertEquals(84.dp, layout.boxHeight(true) + TEAL_FINANCE_FIELD_MESSAGE_GAP + TEAL_FINANCE_FIELD_MESSAGE_LINE)
    }

    @Test
    fun theLineBoxesOfAFieldAreTheLineHeightsOfTheTypographyStyles() {
        assertEquals(TEAL_FINANCE_FIELD_LABEL_LINE.value.sp, TealFinanceTypography.bodySmall.lineHeight)
        assertEquals(TEAL_FINANCE_FIELD_VALUE_LINE.value.sp, TealFinanceTypography.bodyLarge.lineHeight)
        assertEquals(TEAL_FINANCE_FIELD_MESSAGE_LINE.value.sp, TealFinanceTypography.bodySmall.lineHeight)
    }

    @Test
    fun anAccountCardIs102HighInEveryStateAndItsLinesAreAt13_39And68() {
        // AccountCard takes this value as the floor of its height.
        assertEquals(102.dp, tealFinanceAccountCardHeight())
        assertEquals(13.dp, TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL)
        assertEquals(39.dp, TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL + TEAL_FINANCE_ACCOUNT_NAME_LINE + TEAL_FINANCE_ACCOUNT_LINE_GAP)
        assertEquals(
            68.dp,
            TEAL_FINANCE_ACCOUNT_CARD_PADDING_VERTICAL + TEAL_FINANCE_ACCOUNT_NAME_LINE + TEAL_FINANCE_ACCOUNT_LINE_GAP +
                TEAL_FINANCE_ACCOUNT_BALANCE_LINE + TEAL_FINANCE_ACCOUNT_LINE_GAP,
        )
        assertEquals(TealFinanceTypography.titleSmall.lineHeight, TEAL_FINANCE_ACCOUNT_NAME_LINE.value.sp)
        assertEquals(TealFinanceTypography.titleMedium.lineHeight, TEAL_FINANCE_ACCOUNT_BALANCE_LINE.value.sp)
        assertEquals(TealFinanceTypography.bodyMedium.lineHeight, TEAL_FINANCE_ACCOUNT_SUMMARY_LINE.value.sp)
    }

    @Test
    fun theMonthButtonsOfTheBudgetScreenAre40WideLikeTheActionButtonsOfAnAccountCard() {
        assertEquals(40.dp, TEAL_FINANCE_BUDGET_MONTH_BUTTON_SIZE)
        assertEquals(TEAL_FINANCE_ACCOUNT_ACTION_SIZE, TEAL_FINANCE_BUDGET_MONTH_BUTTON_SIZE)
    }

    @Test
    fun theActionIconsOfAnAccountCardAreCentredAt69And29FromTheRightEdgeWithPitch40() {
        val archiveCentre = TEAL_FINANCE_ACCOUNT_CARD_PADDING_END + TEAL_FINANCE_ACCOUNT_ACTION_SIZE / 2
        val editCentre = archiveCentre + TEAL_FINANCE_ACCOUNT_ACTION_SIZE

        assertEquals(40.dp, TEAL_FINANCE_ACCOUNT_ACTION_SIZE)
        assertEquals(29.dp, archiveCentre)
        assertEquals(69.dp, editCentre)
        // On the 358 wide card of the frames: 329 and 289 from the left edge.
        assertEquals(329.dp, 358.dp - archiveCentre)
        assertEquals(289.dp, 358.dp - editCentre)
        assertEquals(17.dp, TEAL_FINANCE_ACCOUNT_CARD_PADDING_START)
    }

    @Test
    fun theArchivedTagIs54By24() {
        assertEquals(24.dp, TEAL_FINANCE_TAG_LINE + TEAL_FINANCE_TAG_PADDING_VERTICAL * 2)
        // Three characters of 12sp.
        assertEquals(54.dp, 36.dp + TEAL_FINANCE_TAG_PADDING_HORIZONTAL * 2)
        assertEquals(TealFinanceTypography.bodySmall.lineHeight, TEAL_FINANCE_TAG_LINE.value.sp)
    }

    @Test
    fun theRadioOptionsOfTheAccountFormHavePitch84AndTheRecordFormKeeps88() {
        val textWidth = 32.dp
        val account = TEAL_FINANCE_COMPACT_RADIO_STYLE
        val record = TEAL_FINANCE_RECORD_RADIO_STYLE
        val accountPitch = account.circle!! + account.textGap + textWidth + account.optionGap
        // With no circle size the Material radio button of the record form frame is 24 (the 20 circle with 2 padding).
        val recordPitch = 24.dp + record.textGap + textWidth + record.optionGap

        assertEquals(20.dp, TEAL_FINANCE_ACCOUNT_RADIO_SIZE)
        assertEquals(TEAL_FINANCE_ACCOUNT_RADIO_SIZE, account.circle)
        assertEquals(84.dp, accountPitch)
        assertNull(record.circle)
        assertEquals(88.dp, recordPitch)
        assertEquals(24.dp, TEAL_FINANCE_RADIO_OPTION_LINE)
        assertEquals(TealFinanceTypography.bodyLarge.lineHeight, TEAL_FINANCE_RADIO_OPTION_LINE.value.sp)
    }

    @Test
    fun bothRadioStylesShareTheGapsOfTheFramesAndOnlyTheCompactOneFixesTheLines() {
        val account = TEAL_FINANCE_COMPACT_RADIO_STYLE
        val record = TEAL_FINANCE_RECORD_RADIO_STYLE

        assertEquals(TEAL_FINANCE_RADIO_OPTION_GAP, account.optionGap)
        assertEquals(TEAL_FINANCE_RADIO_OPTION_GAP, record.optionGap)
        assertEquals(TEAL_FINANCE_RADIO_TEXT_GAP, account.textGap)
        assertEquals(TEAL_FINANCE_RADIO_TEXT_GAP, record.textGap)
        assertEquals(TEAL_FINANCE_TYPE_LABEL_GAP, account.labelGap)
        assertEquals(TEAL_FINANCE_TYPE_LABEL_GAP, record.labelGap)
        assertEquals(TEAL_FINANCE_TYPE_LABEL_LINE, account.labelLine)
        assertEquals(TEAL_FINANCE_RADIO_OPTION_LINE, account.textLine)
        assertNull(record.labelLine)
        assertNull(record.textLine)
        assertEquals(RadioDisabledLook.MUTED_ROW, account.disabledLook)
        assertEquals(RadioDisabledLook.GROUP_DIMMED, record.disabledLook)
    }

    @Test
    fun theTypeFieldOfTheAccountFormIs53High() {
        val style = TEAL_FINANCE_COMPACT_RADIO_STYLE

        assertEquals(53.dp, style.labelLine!! + style.labelGap + style.textLine!!)
        assertEquals(tealFinanceCategoryTypeFieldHeight(), style.labelLine!! + style.labelGap + style.textLine!!)
        assertEquals(TealFinanceTypography.labelLarge.lineHeight, TEAL_FINANCE_TYPE_LABEL_LINE.value.sp)
    }

    @Test
    fun aDisabledRecordTypeGroupIsDimmedAsAWholeWithItsNormalColours() {
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)
            val alpha = TEAL_FINANCE_DISABLED_ROW_ALPHA

            val recordOff = tealFinanceRadioGroupLook(scheme, TEAL_FINANCE_RECORD_RADIO_STYLE, enabled = false, disabledAlpha = alpha)
            val recordOn = tealFinanceRadioGroupLook(scheme, TEAL_FINANCE_RECORD_RADIO_STYLE, enabled = true, disabledAlpha = alpha)

            assertEquals(alpha, recordOff.groupAlpha)
            assertEquals(1f, recordOff.rowAlpha)
            assertEquals(Color.Unspecified, recordOff.labelColor)
            assertEquals(Color.Unspecified, recordOff.optionColor)
            assertEquals(scheme.primary, recordOff.disabledSelected)
            assertEquals(scheme.onSurfaceVariant, recordOff.disabledUnselected)
            assertEquals(1f, recordOn.groupAlpha)
            assertEquals(1f, recordOn.rowAlpha)
        }
    }

    @Test
    fun aDisabledAccountTypeRowIsDimmedWithMutedColours() {
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)
            val muted = tealFinanceDisabledRadioColor(scheme)
            val alpha = TEAL_FINANCE_DISABLED_ROW_ALPHA

            val accountOff = tealFinanceRadioGroupLook(scheme, TEAL_FINANCE_COMPACT_RADIO_STYLE, enabled = false, disabledAlpha = alpha)
            val accountOn = tealFinanceRadioGroupLook(scheme, TEAL_FINANCE_COMPACT_RADIO_STYLE, enabled = true, disabledAlpha = alpha)

            assertEquals(1f, accountOff.groupAlpha)
            assertEquals(alpha, accountOff.rowAlpha)
            assertEquals(tealFinanceSecondaryTextColor(scheme), accountOff.labelColor)
            assertEquals(muted, accountOff.optionColor)
            assertEquals(muted, accountOff.disabledSelected)
            assertEquals(muted, accountOff.disabledUnselected)
            assertEquals(1f, accountOn.groupAlpha)
            assertEquals(1f, accountOn.rowAlpha)
            assertEquals(scheme.onSurface, accountOn.labelColor)
            assertEquals(scheme.onSurface, accountOn.optionColor)
        }
    }

    @Test
    fun theDialogContainerHasPadding24GapsOf16LinesOf30And24AndAMaximumWidthOf312() {
        assertEquals(24.dp, TEAL_FINANCE_DIALOG_PADDING)
        assertEquals(16.dp, TEAL_FINANCE_DIALOG_GAP)
        assertEquals(40.dp, TEAL_FINANCE_DIALOG_BUTTON_HEIGHT)
        assertEquals(312.dp, TEAL_FINANCE_DIALOG_MAX_WIDTH)
        assertEquals(TealFinanceTypography.bodyLarge.lineHeight, TEAL_FINANCE_DIALOG_BODY_LINE.value.sp)
        assertEquals(tealFinanceOverlayTitleStyle(TealFinanceTypography).lineHeight, TEAL_FINANCE_DIALOG_TITLE_LINE.value.sp)
    }

    @Test
    fun theBodyOfADialogGivesEachLineItsFullLineHeight() {
        val style = tealFinanceDialogBodyTextStyle(TealFinanceTypography)

        assertEquals(TealFinanceTypography.bodyLarge.fontSize, style.fontSize)
        assertEquals(TealFinanceTypography.bodyLarge.lineHeight, style.lineHeight)
        assertEquals(LineHeightStyle.Trim.None, style.lineHeightStyle?.trim)
        assertEquals(LineHeightStyle.Alignment.Center, style.lineHeightStyle?.alignment)
    }

    @Test
    fun theButtonsOfADialogAreTheSizesOfItsFrame() {
        // 取消 52 x 40 (24:710), 確認 76 x 40 (24:712), gap 8: the row ends at the dialog padding of 24. Two characters of 14sp are 28 wide.
        val standard = TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS

        assertEquals(52.dp, TEAL_FINANCE_DIALOG_CANCEL_MIN_WIDTH)
        assertEquals(52.dp, standard.cancelMinWidth)
        assertEquals(76.dp, standard.confirmWidthOf(textWidth = 28.dp))
        assertEquals(8.dp, TEAL_FINANCE_DIALOG_BUTTON_GAP)
        assertEquals(
            152.dp,
            TEAL_FINANCE_DIALOG_MAX_WIDTH - TEAL_FINANCE_DIALOG_PADDING - standard.confirmWidthOf(28.dp) - TEAL_FINANCE_DIALOG_BUTTON_GAP -
                standard.cancelWidthOf(28.dp),
        )
    }

    @Test
    fun theButtonPaddingOfADialogIsTheHorizontalPaddingOfItsSizeAndTheVerticalPaddingOfMaterial() {
        val standard = TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS
        val recurring = TEAL_FINANCE_RECURRING_DIALOG_BUTTONS
        val ltr = LayoutDirection.Ltr

        assertEquals(12.dp, standard.cancelContentPadding.calculateLeftPadding(ltr))
        assertEquals(12.dp, standard.cancelContentPadding.calculateRightPadding(ltr))
        assertEquals(24.dp, standard.confirmContentPadding.calculateLeftPadding(ltr))
        assertEquals(24.dp, standard.confirmContentPadding.calculateRightPadding(ltr))
        assertEquals(16.dp, recurring.cancelContentPadding.calculateLeftPadding(ltr))
        assertEquals(16.dp, recurring.confirmContentPadding.calculateRightPadding(ltr))
        // The top and bottom of the Material text button and button.
        assertEquals(ButtonDefaults.TextButtonContentPadding.calculateTopPadding(), standard.cancelContentPadding.calculateTopPadding())
        assertEquals(ButtonDefaults.TextButtonContentPadding.calculateBottomPadding(), standard.cancelContentPadding.calculateBottomPadding())
        assertEquals(ButtonDefaults.ContentPadding.calculateTopPadding(), standard.confirmContentPadding.calculateTopPadding())
        assertEquals(ButtonDefaults.ContentPadding.calculateBottomPadding(), standard.confirmContentPadding.calculateBottomPadding())
    }

    @Test
    fun theSectionLabelOfTheHomePageIs17High() {
        assertEquals(17.dp, TEAL_FINANCE_HOME_SECTION_LABEL_HEIGHT)
    }

    // Layout values of the recurring rule list, the recurring rule form and their dialogs (QA round 4, part E3).

    @Test
    fun theNoteFieldOfTheRecurringRuleFormIsAMultiLineBoxOf96LikeTheRecordForm() {
        // Stage 3 (frames 108:58, 110:2): the note is a multi line box; the other fields stay one line of 60.
        assertEquals(96.dp, tealFinanceTextFieldMinHeight(singleLine = TEAL_FINANCE_RECURRING_NOTE_SINGLE_LINE))
        assertEquals(96.dp, tealFinanceTextFieldMinHeight(singleLine = false))
        assertEquals(60.dp, tealFinanceTextFieldMinHeight(singleLine = true))
        assertEquals(TEAL_FINANCE_FORM_FIELD_LAYOUT.boxHeight(hasError = false), tealFinanceTextFieldMinHeight(singleLine = true))
    }

    @Test
    fun aRuleCardOfTheRecurringListIs178HighAndAddsOnlyTheExtraNoteLines() {
        // RuleCard takes this value as the floor of its height, and the 說明 row takes the note row height as its floor.
        assertEquals(178.dp, tealFinanceRuleCardHeight(noteLines = 1, hasReasons = false))
        assertEquals(193.dp, tealFinanceRuleCardHeight(noteLines = 2, hasReasons = true))
        assertEquals(13.dp, TEAL_FINANCE_RULE_CARD_PADDING_VERTICAL)
        assertEquals(27.dp, TEAL_FINANCE_RULE_TITLE_ROW)
        assertEquals(21.dp, TEAL_FINANCE_RULE_VALUE_ROW)
        assertEquals(4.dp, TEAL_FINANCE_RULE_ROW_GAP)
    }

    @Test
    fun theTitleRowOfARuleCardIs27HighWithTheTypeAt24AndTheAmountAt27() {
        assertEquals(TEAL_FINANCE_RULE_TITLE_ROW, maxOf(TEAL_FINANCE_RULE_TYPE_LINE, TEAL_FINANCE_RULE_AMOUNT_LINE, TEAL_FINANCE_RULE_CHIP_LINE + TEAL_FINANCE_RULE_CHIP_PADDING_VERTICAL * 2))
        assertEquals(24.dp, TEAL_FINANCE_RULE_TYPE_LINE)
        assertEquals(TealFinanceTypography.titleSmall.lineHeight, TEAL_FINANCE_RULE_TYPE_LINE.value.sp)
        assertEquals(27.dp, TEAL_FINANCE_RULE_AMOUNT_LINE)
        assertEquals(TealFinanceTypography.titleMedium.lineHeight, TEAL_FINANCE_RULE_AMOUNT_LINE.value.sp)
    }

    @Test
    fun theStatusChipOfARuleCardIs54By24() {
        // Three characters of 12sp are 36 wide; the line is 18 high.
        assertEquals(54.dp, 36.dp + TEAL_FINANCE_RULE_CHIP_PADDING_HORIZONTAL * 2)
        assertEquals(24.dp, TEAL_FINANCE_RULE_CHIP_LINE + TEAL_FINANCE_RULE_CHIP_PADDING_VERTICAL * 2)
        assertEquals(TealFinanceTypography.labelMedium.lineHeight, TEAL_FINANCE_RULE_CHIP_LINE.value.sp)
    }

    @Test
    fun everyValueRowOfARuleCardIs21HighForAnyTextAndTheLabelLineIs18() {
        assertEquals(TealFinanceTypography.bodyMedium.lineHeight, TEAL_FINANCE_RULE_VALUE_ROW.value.sp)
        assertEquals(TealFinanceTypography.bodySmall.lineHeight, TEAL_FINANCE_RULE_LABEL_LINE.value.sp)
        assertEquals(18.dp, TEAL_FINANCE_RULE_LABEL_LINE)
        assertEquals(21.dp, tealFinanceRuleNoteLine(hasReasons = false))
    }

    @Test
    fun theReasonLinesOfARuleCardAre12spWithLines18HighAndThePlaceholderIs14spWithALine21High() {
        assertEquals(18.dp, tealFinanceRuleNoteLine(hasReasons = true))
        assertEquals(TealFinanceTypography.bodySmall, tealFinanceRuleNoteTextStyle(TealFinanceTypography, hasReasons = true))
        assertEquals(TealFinanceTypography.bodyMedium, tealFinanceRuleNoteTextStyle(TealFinanceTypography, hasReasons = false))
        assertEquals(36.dp, tealFinanceRuleNoteRowHeight(noteLines = 2, hasReasons = true))
        assertEquals(21.dp, tealFinanceRuleNoteRowHeight(noteLines = 1, hasReasons = true))
        assertEquals(21.dp, tealFinanceRuleNoteRowHeight(noteLines = 1, hasReasons = false))
    }

    @Test
    fun theButtonsOfTheRecurringDialogsAre60By40AndTheOtherDialogsKeepTheirOwnWidths() {
        val recurring = TEAL_FINANCE_RECURRING_DIALOG_BUTTONS
        // Two characters of 14sp are 28 wide.
        assertEquals(60.dp, recurring.cancelWidthOf(textWidth = 28.dp))
        assertEquals(60.dp, recurring.confirmWidthOf(textWidth = 28.dp))
        assertEquals(16.dp, recurring.cancelPadding)
        assertEquals(16.dp, recurring.confirmPadding)
        // Their own frame, as before: 取消 52 and 確認 76.
        val standard = TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS
        assertEquals(52.dp, standard.cancelWidthOf(textWidth = 28.dp))
        assertEquals(76.dp, standard.confirmWidthOf(textWidth = 28.dp))
        // The right edge of the row and the gap: 取消 starts at 136 and 確認 at 204 of the 264 wide row (frames 40:697, 40:699).
        val row = 264.dp
        assertEquals(204.dp, row - recurring.confirmWidthOf(28.dp))
        assertEquals(136.dp, row - recurring.confirmWidthOf(28.dp) - TEAL_FINANCE_DIALOG_BUTTON_GAP - recurring.cancelWidthOf(28.dp))
    }

    @Test
    fun theRecurringDialogsShareTheSizeOfTheRecordFormAndTheCategoryDialogsShareTheDefaultSize() {
        // Frames 40:697, 40:699, 49:2051, 49:2053 (recurring rule) and 36:913, 19:481 (record form, budget) draw the same 60 / 16.
        assertSame(TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS, TEAL_FINANCE_RECURRING_DIALOG_BUTTONS)
        assertSame(TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS, TEAL_FINANCE_CATEGORY_DIALOG_BUTTONS)
    }

    @Test
    fun theEmptyMessageCardOfTheRecurringListIs71HighWithTheTextLine25BelowTheTopAndTheOtherCardsKeepTheirPadding() {
        assertEquals(25.dp, TEAL_FINANCE_RECURRING_EMPTY_CARD_PADDING_VERTICAL)
        assertEquals(71.dp, TEAL_FINANCE_RECURRING_EMPTY_CARD_PADDING_VERTICAL * 2 + TEAL_FINANCE_RULE_VALUE_ROW)
        assertEquals(32.dp, TEAL_FINANCE_TABLE_MESSAGE_CARD_PADDING_VERTICAL)
    }

    // Record form, its sheet and dialogs, budget page and budget dialog (QA round 4, part E2)

    @Test
    fun theRecurringMarkOfTheRecordFormIsAChip62By24WithFillAccentAt016AndRadius12() {
        // Frame 36:784: icon 16 at x 8, text 24 wide (two characters of 12sp) at x 28, 10 left on the right side.
        assertEquals(
            62.dp,
            TEAL_FINANCE_RECURRING_MARK_PADDING_START + TEAL_FINANCE_RECURRING_MARK_ICON + TEAL_FINANCE_RECURRING_MARK_GAP + 24.dp +
                TEAL_FINANCE_RECURRING_MARK_PADDING_END,
        )
        assertEquals(28.dp, TEAL_FINANCE_RECURRING_MARK_PADDING_START + TEAL_FINANCE_RECURRING_MARK_ICON + TEAL_FINANCE_RECURRING_MARK_GAP)
        assertEquals(24.dp, TEAL_FINANCE_RECURRING_MARK_HEIGHT)
        assertEquals(12.dp, TEAL_FINANCE_RECURRING_MARK_RADIUS)
        assertEquals(TealFinanceTypography.labelMedium.lineHeight, TEAL_FINANCE_RECURRING_MARK_LINE.value.sp)
        listOf(false, true).forEach { dark ->
            val scheme = tealFinanceColorScheme(dark)
            assertEquals(scheme.primary.copy(alpha = 0.16f), tealFinanceRecurringMarkFill(scheme))
        }
        assertEquals(Color(0xFF00796B).copy(alpha = 0.16f), tealFinanceRecurringMarkFill(tealFinanceColorScheme(dark = false)))
    }

    @Test
    fun theOptionRowsOfTheSheetAre56HighWithAGapOf8SoThePitchIs64() {
        assertEquals(8.dp, TEAL_FINANCE_SHEET_OPTION_GAP)
        assertEquals(64.dp, tealFinanceSheetOptionPitch())
    }

    @Test
    fun theDialogButtonsOfTheRecordFormAndTheBudgetDialogAreTheWidthsOfTheirFrames() {
        // Two characters of 14sp are 28 wide, three 42, four 56.
        val two = TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS
        assertEquals(60.dp, two.cancelWidthOf(28.dp))
        assertEquals(60.dp, two.confirmWidthOf(28.dp))
        val four = TEAL_FINANCE_FOUR_CHARACTER_DIALOG_BUTTONS
        assertEquals(88.dp, four.cancelWidthOf(56.dp))
        assertEquals(88.dp, four.confirmWidthOf(56.dp))
        assertEquals(76.dp, unlimitedButtonWidth(textWidth = 42.dp))
        assertEquals(17.dp, TEAL_FINANCE_UNLIMITED_BUTTON_PADDING)
    }

    @Test
    fun theButtonRowOfTheBudgetDialogHasTheGap60BetweenUnlimitedAndCancel() {
        // Frame 19:477: 264 wide row, 不設限 76, spacer 44, 取消 60, 儲存 60, 8 between neighbours.
        val row = 264.dp
        val buttons = unlimitedButtonWidth(42.dp) + TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS.cancelWidthOf(28.dp) +
            TEAL_FINANCE_TWO_CHARACTER_DIALOG_BUTTONS.confirmWidthOf(28.dp)
        val spacer = row - buttons - TEAL_FINANCE_DIALOG_BUTTON_GAP * 3
        assertEquals(44.dp, spacer)
        assertEquals(60.dp, spacer + TEAL_FINANCE_DIALOG_BUTTON_GAP * 2)
        assertEquals(136.dp, unlimitedButtonWidth(42.dp) + spacer + TEAL_FINANCE_DIALOG_BUTTON_GAP * 2)
    }

    @Test
    fun anAffectedAccountBoxOfTheMinimumBalanceDialogIs68HighForTwoLinesAndAtLeast50HighForOne() {
        // Frames 36:700, 58:68, 58:79, 58:85: padding 13 (the 1 dp border and 12), two text lines of 21. The dialog draws each box with the
        // height of one line as its floor.
        val style = tealFinanceMinimumBalanceEntryTextStyle(TealFinanceTypography)

        assertEquals(13.dp, TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_PADDING)
        assertEquals(68.dp, tealFinanceMinimumBalanceEntryHeight(textLines = 2))
        assertEquals(8.dp, TEAL_FINANCE_MINIMUM_BALANCE_LIST_GAP)
        // A box with one text line is as high as its icon allows (24 + 26).
        assertEquals(50.dp, tealFinanceMinimumBalanceEntryHeight(textLines = 1))
        assertEquals(TealFinanceTypography.labelLarge.lineHeight, TEAL_FINANCE_MINIMUM_BALANCE_ENTRY_TEXT_LINE_HEIGHT.value.sp)
        assertEquals(LineHeightStyle.Trim.None, style.lineHeightStyle?.trim)
        assertEquals(LineHeightStyle.Alignment.Center, style.lineHeightStyle?.alignment)
    }

    @Test
    fun theButtonRowOfTheRecordFormHasAGapOf8WithTheDeleteButtonAnd12WithoutIt() {
        assertEquals(8.dp, tealFinanceFormButtonGap(hasDelete = true))
        assertEquals(12.dp, tealFinanceFormButtonGap(hasDelete = false))
        assertEquals(12.dp, TEAL_FINANCE_FORM_BUTTON_GAP)
    }

    @Test
    fun theHintBlockOfTheRecordFormIs41HighWithTheNextFieldAt61() {
        // Frames 36:346, 36:353: hint line 18 at y 0, link line 21 at y 20 of the 41 high block, 4 below the input box. FieldWithHint takes
        // the block height as the floor of its block.
        val block = TEAL_FINANCE_RECORD_HINT_BLOCK
        assertEquals(41.dp, block.height)
        assertEquals(61.dp, TEAL_FINANCE_HINT_GAP + block.height + TEAL_FINANCE_FORM_FIELD_GAP)
        assertEquals(TealFinanceTypography.bodySmall.lineHeight, block.hintLine.value.sp)
        assertEquals(TealFinanceTypography.labelLarge.lineHeight, block.linkLine.value.sp)
    }

    @Test
    fun theBudgetDialogFieldIs62HighWithTheMessageAtTheFieldLeftAndTheOtherFormsKeepTheirOwnBox() {
        val dialog = TEAL_FINANCE_BUDGET_DIALOG_FIELD_LAYOUT
        assertEquals(10.dp, dialog.textInset(hasError = false))
        assertEquals(62.dp, dialog.boxHeight(hasError = false))
        assertEquals(62.dp, dialog.boxHeight(hasError = true))
        assertEquals(0.dp, dialog.messageInset)
        assertEquals(84.dp, dialog.boxHeight(hasError = true) + TEAL_FINANCE_FIELD_MESSAGE_GAP + TEAL_FINANCE_FIELD_MESSAGE_LINE)
        val form = TEAL_FINANCE_FORM_FIELD_LAYOUT
        assertEquals(60.dp, form.boxHeight(hasError = false))
        assertEquals(62.dp, form.boxHeight(hasError = true))
        assertEquals(16.dp, form.messageInset)
        assertEquals(60.dp, tealFinanceTextFieldMinHeight(singleLine = true))
        assertEquals(62.dp, tealFinanceTextFieldMinHeight(singleLine = true, layout = dialog))
        assertEquals(96.dp, tealFinanceTextFieldMinHeight(singleLine = false))
    }

    @Test
    fun theBudgetDialogIs286HighAndAddsTheMessageLineToBecome308() {
        // Frames 19:470, 54:443, 54:552, 19:687 (286) and 19:578 (308); the note line 套用範圍說明 is at 188 and at 210. The dialog takes the
        // height as its floor.
        val top = TEAL_FINANCE_DIALOG_PADDING + TEAL_FINANCE_DIALOG_TITLE_LINE + TEAL_FINANCE_DIALOG_GAP
        val field = top + TEAL_FINANCE_BUDGET_DIALOG_SUBTITLE_LINE + TEAL_FINANCE_DIALOG_GAP
        val noteWithoutError = field + TEAL_FINANCE_BUDGET_DIALOG_FIELD_LAYOUT.boxHeight(false) + TEAL_FINANCE_DIALOG_GAP
        val noteWithError = field + TEAL_FINANCE_BUDGET_DIALOG_FIELD_LAYOUT.boxHeight(true) +
            TEAL_FINANCE_FIELD_MESSAGE_GAP + TEAL_FINANCE_FIELD_MESSAGE_LINE + TEAL_FINANCE_DIALOG_GAP

        assertEquals(286.dp, tealFinanceBudgetDialogHeight(hasError = false))
        assertEquals(308.dp, tealFinanceBudgetDialogHeight(hasError = true))
        assertEquals(70.dp, top)
        assertEquals(110.dp, field)
        assertEquals(188.dp, noteWithoutError)
        assertEquals(210.dp, noteWithError)
        assertEquals(176.dp, field + 62.dp + TEAL_FINANCE_FIELD_MESSAGE_GAP)
        assertEquals(TealFinanceTypography.bodyLarge.lineHeight, TEAL_FINANCE_BUDGET_DIALOG_SUBTITLE_LINE.value.sp)
        assertEquals(TealFinanceTypography.bodySmall.lineHeight, TEAL_FINANCE_BUDGET_DIALOG_NOTE_LINE.value.sp)
    }

    @Test
    fun theNoteBlockOfTheRecordFormIs118HighWithACounterLineOf18() {
        // Frames 36:50, 36:55: box 96, gap 4, counter line 18.
        assertEquals(18.dp, TEAL_FINANCE_FIELD_MESSAGE_LINE)
        assertEquals(118.dp, tealFinanceTextFieldMinHeight(singleLine = false) + TEAL_FINANCE_FIELD_MESSAGE_GAP + TEAL_FINANCE_FIELD_MESSAGE_LINE)
    }

    @Test
    fun aBudgetCardIs137HighWithTheBarAnd117WithoutItAndTheSummaryBlockIs47() {
        // Frames 19:43, 19:57: content at 17; title 24; 12; summary 47 (label 18, gap 2, value 24 or 27); 12; bar 8.
        // BudgetCard takes the card height as its floor and the bar is drawn with the bar height constant.
        assertEquals(8.dp, TEAL_FINANCE_BUDGET_BAR_HEIGHT)
        assertEquals(47.dp, tealFinanceBudgetSummaryHeight())
        assertEquals(137.dp, tealFinanceBudgetCardHeight(hasBar = true))
        assertEquals(117.dp, tealFinanceBudgetCardHeight(hasBar = false))
        assertEquals(53.dp, TEAL_FINANCE_BUDGET_CARD_CONTENT_INSET + TEAL_FINANCE_BUDGET_TITLE_LINE + TEAL_FINANCE_BUDGET_CARD_GAP) // summary top 19:45
        assertEquals(112.dp, TEAL_FINANCE_BUDGET_CARD_CONTENT_INSET + TEAL_FINANCE_BUDGET_TITLE_LINE + TEAL_FINANCE_BUDGET_CARD_GAP +
            tealFinanceBudgetSummaryHeight() + TEAL_FINANCE_BUDGET_CARD_GAP) // bar top 19:55
    }

    @Test
    fun theValueBoxesOfABudgetCardAre24And27HighAndTheLabelBoxIs18() {
        assertEquals(24.dp, TEAL_FINANCE_BUDGET_VALUE_LINE)
        assertEquals(27.dp, TEAL_FINANCE_BUDGET_REMAINING_LINE)
        assertEquals(18.dp, TEAL_FINANCE_BUDGET_LABEL_LINE)
        assertEquals(TealFinanceTypography.bodyLarge.lineHeight, TEAL_FINANCE_BUDGET_VALUE_LINE.value.sp)
        assertEquals(TealFinanceTypography.titleMedium.lineHeight, TEAL_FINANCE_BUDGET_REMAINING_LINE.value.sp)
        assertEquals(TealFinanceTypography.bodySmall.lineHeight, TEAL_FINANCE_BUDGET_LABEL_LINE.value.sp)
        assertEquals(TealFinanceTypography.titleSmall.lineHeight, TEAL_FINANCE_BUDGET_TITLE_LINE.value.sp)
    }

    // Category list and category dialogs, position of every dialog (QA round 4, part E4).

    @Test
    fun theDrawnPartsOfTheCategoryListStartAt72() {
        // Frames 29:8, 29:9, 29:13: title row 56 and content padding 16 (the first card at 124 is asserted with the account list).
        assertEquals(72.dp, TEAL_FINANCE_PAGE_TITLE_ROW_HEIGHT + TEAL_FINANCE_LIST_PAGE_PADDING)
    }

    @Test
    fun aCategoryCardIs72HighForAnyNameWithAPitchOf80AndATagOf54By20() {
        // Frames 29:19 (card 72), 29:20 (text group 46 at x 17, y 13), 29:21 (name 24), 29:22 (tag row at y 26), 29:23 (tag 54 x 20).
        assertEquals(20.dp, tealFinanceCategoryTagHeight())
        assertEquals(54.dp, 36.dp + TEAL_FINANCE_CATEGORY_TAG_PADDING_HORIZONTAL * 2)
        assertEquals(46.dp, TEAL_FINANCE_CATEGORY_NAME_LINE + TEAL_FINANCE_CATEGORY_LINE_GAP + tealFinanceCategoryTagHeight())
        assertEquals(72.dp, tealFinanceCategoryCardHeight())
        assertEquals(80.dp, tealFinanceCategoryCardHeight() + TEAL_FINANCE_CATEGORY_CARD_GAP)
        assertEquals(TealFinanceTypography.titleSmall.lineHeight, TEAL_FINANCE_CATEGORY_NAME_LINE.value.sp)
        assertEquals(TealFinanceTypography.labelMedium.lineHeight, TEAL_FINANCE_CATEGORY_TAG_LINE.value.sp)
    }

    @Test
    fun theActionButtonsOfACategoryCardAre40By40AtY16AndEndNineFromTheCardEdge() {
        // Frame 29:25: x 269, y 16, two 40 x 40 buttons on a 358 card.
        assertEquals(16.dp, (tealFinanceCategoryCardHeight() - TEAL_FINANCE_CATEGORY_ACTION_SIZE) / 2)
        assertEquals(269.dp, 358.dp - TEAL_FINANCE_CATEGORY_CARD_PADDING_END - TEAL_FINANCE_CATEGORY_ACTION_SIZE * 2)
        assertEquals(17.dp, TEAL_FINANCE_CATEGORY_CARD_PADDING_START)
    }

    @Test
    fun theEmptyCardOfTheCategoryListIs96HighWithTheTextLineCentred() {
        // Frame 29:378: 96 high, the text line 21 at y 37.5.
        assertEquals(96.dp, TEAL_FINANCE_CATEGORY_EMPTY_CARD_PADDING_VERTICAL * 2 + TEAL_FINANCE_CATEGORY_EMPTY_TEXT_LINE)
        assertEquals(37.5.dp, TEAL_FINANCE_CATEGORY_EMPTY_CARD_PADDING_VERTICAL)
        assertEquals(32.dp, TEAL_FINANCE_TABLE_MESSAGE_CARD_PADDING_VERTICAL)
    }

    @Test
    fun theCancelButtonOfTheCategoryDialogsIs52Wide() {
        // Frames 31:186, 31:379, 31:1133, 31:1316, 64:459: 52 x 40; it starts at 152 in the dialog like the cancel button of every size S dialog.
        assertEquals(52.dp, TEAL_FINANCE_CATEGORY_DIALOG_BUTTONS.cancelWidthOf(textWidth = 28.dp))
    }

    @Test
    fun theTypeOptionsOfTheAddCategoryDialogHaveTheTextAt52And136() {
        // Frames 31:174 to 31:180: circle 20 at x 0 and 84, text at x 28 of each option, 24 left of the dialog. The pitch of 84 is asserted
        // with the style of the account form that the dialog shares.
        val style = TEAL_FINANCE_COMPACT_RADIO_STYLE
        val pitch = style.circle!! + style.textGap + 32.dp + style.optionGap
        assertEquals(52.dp, TEAL_FINANCE_DIALOG_PADDING + style.circle!! + style.textGap)
        assertEquals(108.dp, TEAL_FINANCE_DIALOG_PADDING + pitch)
        assertEquals(136.dp, TEAL_FINANCE_DIALOG_PADDING + pitch + style.circle!! + style.textGap)
        assertEquals(53.dp, tealFinanceCategoryTypeFieldHeight())
    }

    @Test
    fun theFieldOfTheCategoryDialogsIs62HighInTheNormalStateAndTheFormFieldsKeep60() {
        // Frames 31:182, 31:1129: text group at y 10, box 62; the message line stays 16 right of the box left.
        assertEquals(62.dp, TEAL_FINANCE_CATEGORY_DIALOG_FIELD_LAYOUT.boxHeight(hasError = false))
        assertEquals(62.dp, TEAL_FINANCE_CATEGORY_DIALOG_FIELD_LAYOUT.boxHeight(hasError = true))
        assertEquals(10.dp, TEAL_FINANCE_CATEGORY_DIALOG_FIELD_LAYOUT.textInset(hasError = false))
        assertEquals(16.dp, TEAL_FINANCE_CATEGORY_DIALOG_FIELD_LAYOUT.messageInset)
        assertEquals(60.dp, TEAL_FINANCE_FORM_FIELD_LAYOUT.boxHeight(hasError = false))
    }

    @Test
    fun theCategoryDialogsAre281And212HighAnd303And234HighWithAMessageLine() {
        // Frames 31:190, 31:383, 31:1137, 31:1320. NameDialog takes the height as its floor.
        assertEquals(281.dp, tealFinanceCategoryDialogHeight(chooseType = true, hasError = false))
        assertEquals(303.dp, tealFinanceCategoryDialogHeight(chooseType = true, hasError = true))
        assertEquals(212.dp, tealFinanceCategoryDialogHeight(chooseType = false, hasError = false))
        assertEquals(234.dp, tealFinanceCategoryDialogHeight(chooseType = false, hasError = true))
    }

    @Test
    fun aDialogWindowIsLaidOutInTheWholeScreenSoTheDialogIsCentredInIt() {
        // Frames 31:190, 31:1137, 32:530 ...: the container is centred in the 844 high frame, not between the system bars.
        val properties = tealFinanceDialogProperties()

        assertEquals(false, properties.decorFitsSystemWindows)
        assertEquals(false, properties.usePlatformDefaultWidth)
        assertEquals(true, properties.dismissOnClickOutside)
        assertEquals(true, properties.dismissOnBackPress)
    }

    @Test
    fun theWindowOfTheCentredDatePickerDialogIsLaidOutInTheWholeScreenSoTheDialogIsCentredInIt() {
        // F-2: the date picker dialog of 到期日 and 起始日 is centred in the whole screen like the other dialogs.
        val properties = tealFinanceDatePickerDialogProperties()

        assertEquals(false, properties.decorFitsSystemWindows)
        assertEquals(false, properties.usePlatformDefaultWidth)
        assertEquals(true, properties.dismissOnClickOutside)
        assertEquals(true, properties.dismissOnBackPress)
    }

    // The width of a dialog button for a label [textWidth] wide: the minimum width, or the label with the padding on both sides.
    private fun DialogButtonSize.cancelWidthOf(textWidth: Dp): Dp = maxOf(cancelMinWidth, textWidth + cancelPadding * 2)

    private fun DialogButtonSize.confirmWidthOf(textWidth: Dp): Dp = maxOf(confirmMinWidth, textWidth + confirmPadding * 2)

    private fun unlimitedButtonWidth(textWidth: Dp): Dp =
        maxOf(TEAL_FINANCE_UNLIMITED_BUTTON_MIN_WIDTH, textWidth + TEAL_FINANCE_UNLIMITED_BUTTON_PADDING * 2)
}
