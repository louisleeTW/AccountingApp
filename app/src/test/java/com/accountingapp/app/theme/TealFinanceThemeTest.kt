package com.accountingapp.app.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.contentColorFor
import androidx.compose.ui.graphics.Color
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.presentation.DIALOG_DIM_AMOUNT
import com.accountingapp.presentation.SnackbarStyle
import com.accountingapp.presentation.pageDimAmount
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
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

            assertEquals(warning.copy(alpha = 0.12f), tealFinanceMinimumLineFill(warning))
        }
        assertEquals(Color(0xFFB26A00).copy(alpha = 0.12f), tealFinanceMinimumLineFill(tealFinanceExtraColors(dark = false).warning))
    }

    @Test
    fun theTextOfAMinimumBalanceLineIs14MediumWithAGapOf12() {
        val style = tealFinanceMinimumLineTextStyle(TealFinanceTypography)

        assertEquals(14.sp, style.fontSize)
        assertEquals(FontWeight.Medium, style.fontWeight)
        assertEquals(12.dp, TEAL_FINANCE_MINIMUM_LINE_GAP)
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
    fun theDimBehindADialogIsBlackAt040InBothThemes() {
        listOf(false, true).forEach { dark ->
            assertEquals(Color.Black.copy(alpha = 0.40f), tealFinanceDialogDimColor(tealFinanceColorScheme(dark), pageDimAmount(1)))
        }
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
    fun theDrawnPartOfAButtonAnIconButtonAndAToggleIs40HighAndMaterialAddsNothingToTheLayout() {
        assertEquals(40.dp, TEAL_FINANCE_CONTROL_HEIGHT)
        assertEquals(40.dp, TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT)
        assertEquals(40.dp, TEAL_FINANCE_DIALOG_BUTTON_HEIGHT)
        assertEquals(40.dp, TEAL_FINANCE_FORM_BUTTON_ROW_HEIGHT)
    }

    @Test
    fun theFirstCardOfTheAccountListStartsAt124BelowTheTopOfThePageTitleRow() {
        val titleRow = 56.dp
        val contentPadding = 16.dp

        assertEquals(124.dp, titleRow + contentPadding + TEAL_FINANCE_PAGE_ACTION_ROW_HEIGHT + TEAL_FINANCE_LIST_GAP)
    }

    @Test
    fun theButtonRowOfAFormEnds16AboveThePageBottom() {
        assertEquals(16.dp, TEAL_FINANCE_FORM_BUTTON_ROW_PADDING)
        assertEquals(72.dp, TEAL_FINANCE_FORM_BUTTON_ROW_HEIGHT + TEAL_FINANCE_FORM_BUTTON_ROW_PADDING * 2)
    }

    @Test
    fun aFieldBoxIs60HighAndAFieldBoxWithAnErrorIs62HighWithItsTextGroupOnePointLower() {
        assertEquals(9.dp, tealFinanceFieldTextInset(hasError = false))
        assertEquals(10.dp, tealFinanceFieldTextInset(hasError = true))
        assertEquals(60.dp, tealFinanceFieldBoxHeight(hasError = false))
        assertEquals(62.dp, tealFinanceFieldBoxHeight(hasError = true))
    }

    @Test
    fun aFieldWithItsMessageLineIs82HighAndWithAnErrorIs84High() {
        assertEquals(82.dp, tealFinanceFieldBoxHeight(false) + TEAL_FINANCE_FIELD_MESSAGE_GAP + TEAL_FINANCE_FIELD_MESSAGE_LINE)
        assertEquals(84.dp, tealFinanceFieldBoxHeight(true) + TEAL_FINANCE_FIELD_MESSAGE_GAP + TEAL_FINANCE_FIELD_MESSAGE_LINE)
    }

    @Test
    fun theLineBoxesOfAFieldAreTheLineHeightsOfTheTypographyStyles() {
        assertEquals(TEAL_FINANCE_FIELD_LABEL_LINE.value.sp, TealFinanceTypography.bodySmall.lineHeight)
        assertEquals(TEAL_FINANCE_FIELD_VALUE_LINE.value.sp, TealFinanceTypography.bodyLarge.lineHeight)
        assertEquals(TEAL_FINANCE_FIELD_MESSAGE_LINE.value.sp, TealFinanceTypography.bodySmall.lineHeight)
    }

    @Test
    fun anAccountCardIs102HighInEveryStateAndItsLinesAreAt13_39And68() {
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
        val accountPitch = TEAL_FINANCE_ACCOUNT_RADIO_SIZE + TEAL_FINANCE_RADIO_TEXT_GAP + textWidth + TEAL_FINANCE_RADIO_OPTION_GAP
        // The Material radio button of the record form frame is 24 (the 20 circle with 2 padding).
        val recordPitch = 24.dp + TEAL_FINANCE_RADIO_TEXT_GAP + textWidth + TEAL_FINANCE_RADIO_OPTION_GAP

        assertEquals(20.dp, TEAL_FINANCE_ACCOUNT_RADIO_SIZE)
        assertEquals(84.dp, accountPitch)
        assertEquals(88.dp, recordPitch)
        assertEquals(24.dp, TEAL_FINANCE_RADIO_OPTION_LINE)
        assertEquals(TealFinanceTypography.bodyLarge.lineHeight, TEAL_FINANCE_RADIO_OPTION_LINE.value.sp)
    }

    @Test
    fun theTypeFieldOfTheAccountFormIs53High() {
        assertEquals(53.dp, TEAL_FINANCE_TYPE_LABEL_LINE + 8.dp + TEAL_FINANCE_RADIO_OPTION_LINE)
        assertEquals(TealFinanceTypography.labelLarge.lineHeight, TEAL_FINANCE_TYPE_LABEL_LINE.value.sp)
    }

    @Test
    fun aDialogWithAThreeLineBodyIs222HighAndOneWithAOneLineBodyIs174High() {
        assertEquals(222.dp, tealFinanceDialogHeight(bodyLines = 3))
        assertEquals(174.dp, tealFinanceDialogHeight(bodyLines = 1))
        assertEquals(24.dp, TEAL_FINANCE_DIALOG_PADDING)
        assertEquals(16.dp, TEAL_FINANCE_DIALOG_GAP)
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
        // 取消 52 x 40 (24:710), 確認 76 x 40 (24:712), gap 8: the row ends at the dialog padding of 24.
        assertEquals(52.dp, TEAL_FINANCE_DIALOG_CANCEL_MIN_WIDTH)
        assertEquals(76.dp, 28.dp + 24.dp * 2)
        assertEquals(8.dp, TEAL_FINANCE_DIALOG_BUTTON_GAP)
        assertEquals(152.dp, 312.dp - TEAL_FINANCE_DIALOG_PADDING - 76.dp - TEAL_FINANCE_DIALOG_BUTTON_GAP - TEAL_FINANCE_DIALOG_CANCEL_MIN_WIDTH)
    }

    @Test
    fun theSectionLabelOfTheHomePageIs17High() {
        assertEquals(17.dp, TEAL_FINANCE_HOME_SECTION_LABEL_HEIGHT)
    }

    // Layout values of the recurring rule list, the recurring rule form and their dialogs (QA round 4, part E3).

    @Test
    fun theNoteFieldOfTheRecurringRuleFormIsAOneLineFieldOf60WhileTheRecordFormKeepsItsNoteBoxOf96() {
        assertEquals(60.dp, tealFinanceTextFieldMinHeight(singleLine = TEAL_FINANCE_RECURRING_NOTE_SINGLE_LINE))
        assertEquals(96.dp, tealFinanceTextFieldMinHeight(singleLine = false))
        assertEquals(tealFinanceFieldBoxHeight(hasError = false), tealFinanceTextFieldMinHeight(singleLine = true))
    }

    @Test
    fun aRuleCardOfTheRecurringListIs178HighAndAddsOnlyTheExtraNoteLines() {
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
        assertEquals(60.dp, recurring.cancelWidth(textWidth = 28.dp))
        assertEquals(60.dp, recurring.confirmWidth(textWidth = 28.dp))
        assertEquals(16.dp, recurring.cancelPadding)
        assertEquals(16.dp, recurring.confirmPadding)
        // Their own frame, as before: 取消 52 and 確認 76.
        val standard = TEAL_FINANCE_DEFAULT_DIALOG_BUTTONS
        assertEquals(52.dp, standard.cancelWidth(textWidth = 28.dp))
        assertEquals(76.dp, standard.confirmWidth(textWidth = 28.dp))
        // The right edge of the row and the gap: 取消 starts at 136 and 確認 at 204 of the 264 wide row (frames 40:697, 40:699).
        val row = 264.dp
        assertEquals(204.dp, row - recurring.confirmWidth(28.dp))
        assertEquals(136.dp, row - recurring.confirmWidth(28.dp) - TEAL_FINANCE_DIALOG_BUTTON_GAP - recurring.cancelWidth(28.dp))
    }

    @Test
    fun theRecurringDeleteDialogIs198HighWithATwoLineBodyAndTheDiscardDialogIs174High() {
        assertEquals(198.dp, tealFinanceDialogHeight(bodyLines = 2))
        assertEquals(174.dp, tealFinanceDialogHeight(bodyLines = 1))
        assertEquals(16.dp, TEAL_FINANCE_DIALOG_GAP)
        assertEquals(24.dp, TEAL_FINANCE_DIALOG_PADDING)
    }

    @Test
    fun theEmptyMessageCardOfTheRecurringListIs71HighWithTheTextLine25BelowTheTopAndTheOtherCardsKeepTheirPadding() {
        assertEquals(25.dp, TEAL_FINANCE_RECURRING_EMPTY_CARD_PADDING_VERTICAL)
        assertEquals(71.dp, TEAL_FINANCE_RECURRING_EMPTY_CARD_PADDING_VERTICAL * 2 + TEAL_FINANCE_RULE_VALUE_ROW)
        assertEquals(32.dp, TEAL_FINANCE_TABLE_MESSAGE_CARD_PADDING_VERTICAL)
    }
}
