package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * The payment form as a page of the app (信用卡-繳款.md 窄版呈現, 欄位說明; frames 202:584, 202:1005 for the button block at the
 * bottom, 202:1200 and 202:1245 for the snackbar, 202:808 for the title of the account sheet). The form has text fields, so it moves
 * above the keyboard; it never reads again after a catch-up. The add form has one button row; the edit form has 刪除 above it.
 */
class PaymentFormPageKindTest {
    private val forms = listOf(PageKind.PaymentForm, PageKind.PaymentEditForm)

    @Test
    fun bothPaymentFormsMoveAboveTheKeyboardBecauseTheyHaveTextFieldsAndAButtonRow() {
        forms.forEach { assertTrue(it.takesKeyboardInset(), it.name) }
    }

    @Test
    fun bothPaymentFormsNeverReadAgainAfterACatchUpAndTheirInputIsKept() {
        val outcome = CatchUpOutcome("已補建 3 筆週期紀錄。", isError = false, reload = true)

        forms.forEach { page ->
            assertFalse(page.reloadsAfterCatchUp, page.name)
            val effect = catchUpEffect(page, dialogOpen = false, outcome = outcome)
            assertEquals("已補建 3 筆週期紀錄。", effect.message, page.name)
            assertFalse(effect.reload, page.name)
            assertFalse(effect.reloadWhenDialogCloses, page.name)
        }
    }

    @Test
    fun theAddFormDrawsTheStandardSnackbar72AboveTheBottomAboveTheButtonRow() {
        val placement = snackbarPlacement(PageKind.PaymentForm)

        assertEquals(SnackbarStyle.STANDARD, placement.style)
        assertEquals(72, placement.bottomOffsetDp)
    }

    @Test
    fun theEditFormDrawsTheSnackbarAboveTheDeleteButtonToo() {
        val placement = snackbarPlacement(PageKind.PaymentEditForm)

        assertEquals(SnackbarStyle.STANDARD, placement.style)
        // 16 + the button row 40 + 16 + the button 刪除 40 + 16 under the 16 of the add form: 72 + 40 + 16.
        assertEquals(128, placement.bottomOffsetDp)
    }

    @Test
    fun theTitleOfTheAccountSheetIsTheTextOfFrame202_808() {
        assertEquals("選擇扣款帳戶", PaymentFormTexts.ACCOUNT_SHEET_TITLE)
    }

    @Test
    fun theCounterOfTheNoteShowsTheLengthOfTheNoteOver100() {
        val empty = PaymentForm(amountText = "", date = CalendarDate(2026, 11, 25), accountId = null, note = "")

        assertEquals("0 / 100", empty.noteCounter)
        assertEquals("12 / 100", empty.copy(note = "十二個字的備註用來數字數").noteCounter)
        assertEquals("101 / 100", empty.copy(note = "a".repeat(101)).noteCounter)
    }

    @Test
    fun theFormGivesItsEntryAndTheCardPageAsTheReturnPageForAnAddAndAnEditFromTheMonthList() {
        assertEquals(PaymentFormOrigin.CardPage, paymentFormReturnPage(PaymentFormEntry.Add("c1"), PaymentFormOrigin.MonthList(YearMonth(2026, 10))))
        assertEquals(PaymentFormOrigin.MonthList(YearMonth(2026, 10)), paymentFormReturnPage(PaymentFormEntry.Edit("p1"), PaymentFormOrigin.MonthList(YearMonth(2026, 10))))
        assertEquals(PaymentFormOrigin.CardPage, paymentFormReturnPage(PaymentFormEntry.Edit("p1"), PaymentFormOrigin.CardPage))
    }
}
