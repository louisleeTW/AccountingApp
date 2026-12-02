package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The card form as a page of the app (信用卡-新增編輯.md 窄版呈現; frames 200:679 and 200:732 for the snackbar, 200:28 for the button row
 * at the bottom). The form has text fields, so it moves above the keyboard; it never reads again after a catch-up.
 */
class CardFormPageKindTest {
    @Test
    fun theCardFormMovesAboveTheKeyboardBecauseItHasTextFieldsAndAButtonRow() {
        assertTrue(PageKind.CardForm.takesKeyboardInset())
    }

    @Test
    fun theCardFormNeverReadsAgainAfterACatchUpAndItsInputIsKept() {
        assertFalse(PageKind.CardForm.reloadsAfterCatchUp)
        val outcome = CatchUpOutcome("已補建 3 筆週期紀錄。", isError = false, reload = true)

        val effect = catchUpEffect(PageKind.CardForm, dialogOpen = false, outcome = outcome)

        assertEquals("已補建 3 筆週期紀錄。", effect.message)
        assertFalse(effect.reload)
        assertFalse(effect.reloadWhenDialogCloses)
    }

    @Test
    fun theCardFormDrawsTheStandardSnackbar72AboveTheBottomAboveTheButtonRow() {
        val placement = snackbarPlacement(PageKind.CardForm)

        assertEquals(SnackbarStyle.STANDARD, placement.style)
        assertEquals(72, placement.bottomOffsetDp)
    }

    @Test
    fun theTitlesOfTheTwoBottomSheetsAreTheTextsOfTheFrames() {
        assertEquals("選擇綁定帳戶", CardFormTexts.BOUND_SHEET_TITLE)
        assertEquals("選擇回饋帳戶", CardFormTexts.REWARD_SHEET_TITLE)
    }
}
