package com.accountingapp.app

import com.accountingapp.app.theme.TEAL_FINANCE_FETCH_RATE_BUTTON_DISABLED_ALPHA
import com.accountingapp.presentation.FieldLook
import com.accountingapp.presentation.LineItemView
import com.accountingapp.presentation.PastItemRow
import com.accountingapp.presentation.StorePickerState
import com.accountingapp.presentation.StoreSort
import kotlin.test.Test
import kotlin.test.assertEquals

/** The values that the line items, the store field, and the two sheets of the record form draw (frames 76:634, 77:294, 77:711, 78:368, 78:895). */
class RecordItemsAndStoreTest {
    private fun item(quantityError: String? = null, discountError: String? = null) = LineItemView(
        key = 1, name = "", unitPrice = "", quantity = "1", discount = "0",
        nameError = null, unitPriceError = null, quantityError = quantityError, discountError = discountError, subtotalText = "-",
    )

    private fun picker(sort: StoreSort = StoreSort.DEFAULT, loading: Boolean = false, sortEnabled: Boolean = true) = StorePickerState(
        sort = sort, loading = loading, sortEnabled = sortEnabled, rows = emptyList(), emptyText = null, message = null, addFormOpen = false, closed = false,
    )

    private fun row(checked: Boolean, enabled: Boolean = true) = PastItemRow("k", "鮮奶", "NT$ 89", checked, enabled, disabledTitle = null)

    // --- the messages under the quantity and the discount ---

    @Test
    fun anItemWithoutAQuantityOrDiscountMessageDrawsNoMessageUnderTheRow() {
        assertEquals(emptyList(), quantityDiscountMessages(item()))
    }

    @Test
    fun theQuantityMessageComesBeforeTheDiscountMessageUnderTheRow() {
        val both = item(quantityError = "數量須為 1 到 999 的整數。", discountError = "折扣不可大於單價乘以數量。")

        assertEquals(listOf("數量須為 1 到 999 的整數。", "折扣不可大於單價乘以數量。"), quantityDiscountMessages(both))
        assertEquals(listOf("數量須為 1 到 999 的整數。"), quantityDiscountMessages(item(quantityError = "數量須為 1 到 999 的整數。")))
        assertEquals(listOf("折扣不可大於單價乘以數量。"), quantityDiscountMessages(item(discountError = "折扣不可大於單價乘以數量。")))
    }

    // --- the option that the sort of the sheet shows ---

    @Test
    fun theSortShowsTheChosenOptionWhileThePositionIsRequested() {
        assertEquals(StoreSort.DISTANCE, pickerShownSort(picker(StoreSort.DEFAULT, loading = true, sortEnabled = false), choosing = StoreSort.DISTANCE))
    }

    @Test
    fun theSortShowsTheOptionOfTheListWhenNothingWaitsOrTheRequestFailed() {
        assertEquals(StoreSort.DEFAULT, pickerShownSort(picker(StoreSort.DEFAULT), choosing = null))
        assertEquals(StoreSort.DISTANCE, pickerShownSort(picker(StoreSort.DISTANCE), choosing = null))
        assertEquals(StoreSort.DEFAULT, pickerShownSort(picker(StoreSort.DEFAULT), choosing = StoreSort.DISTANCE))
    }

    @Test
    fun theStoreListAndTheSheetShowTheSameOptionForTheSameStateOfTheSort() {
        // One rule for both: the chosen option shows only while the position is requested (loading, sort off).
        assertEquals(StoreSort.DISTANCE, shownSort(loading = true, sortEnabled = false, sort = StoreSort.DEFAULT, choosing = StoreSort.DISTANCE))
        assertEquals(StoreSort.DEFAULT, shownSort(loading = true, sortEnabled = true, sort = StoreSort.DEFAULT, choosing = StoreSort.DISTANCE))
        assertEquals(StoreSort.DEFAULT, shownSort(loading = false, sortEnabled = false, sort = StoreSort.DEFAULT, choosing = StoreSort.DISTANCE))
        assertEquals(StoreSort.DISTANCE, shownSort(loading = true, sortEnabled = false, sort = StoreSort.DISTANCE, choosing = null))
    }

    // --- the store field ---

    @Test
    fun theStoreFieldIsDimmedTo06WhileItsOptionsLoadAndDrawnFullWhenTheyFailedAsTheFrameDoes() {
        assertEquals(0.6f, storeFieldAlpha(FieldLook.Loading))
        assertEquals(1f, storeFieldAlpha(FieldLook.Normal))
        assertEquals(1f, storeFieldAlpha(FieldLook.Dimmed))
    }

    @Test
    fun theStoreFieldDrawsTheSpinnerWhileLoadingThenTheCloseIconOfAStoreThenTheArrow() {
        assertEquals(StoreFieldTrailing.Spinner, storeFieldTrailing(FieldLook.Loading, showsClear = false))
        assertEquals(StoreFieldTrailing.Spinner, storeFieldTrailing(FieldLook.Loading, showsClear = true))
        assertEquals(StoreFieldTrailing.Close, storeFieldTrailing(FieldLook.Normal, showsClear = true))
        assertEquals(StoreFieldTrailing.Arrow, storeFieldTrailing(FieldLook.Normal, showsClear = false))
        assertEquals(StoreFieldTrailing.Arrow, storeFieldTrailing(FieldLook.Dimmed, showsClear = false))
    }

    // --- the disabled fields and buttons ---

    @Test
    fun theAmountThatTheItemsCalculateIsDrawnAt06WhenItCannotBeTyped() {
        assertEquals(0.6f, fieldAlpha(FieldKind.Calculated, enabled = false))
        assertEquals(1f, fieldAlpha(FieldKind.Calculated, enabled = true))
    }

    @Test
    fun aPillButtonThatCannotBePressedIsDrawnAt038() {
        assertEquals(0.38f, TEAL_FINANCE_FETCH_RATE_BUTTON_DISABLED_ALPHA)
        assertEquals(TEAL_FINANCE_FETCH_RATE_BUTTON_DISABLED_ALPHA, pillButtonAlpha(enabled = false))
        assertEquals(1f, pillButtonAlpha(enabled = true))
    }

    // --- a row of the past items ---

    @Test
    fun aCheckedRowHasTheNameInMediumAndTheAccentColourAnUncheckedRowInRegularAndTheTextColour() {
        val checked = pastItemRowLook(row(checked = true))
        val unchecked = pastItemRowLook(row(checked = false))

        assertEquals(PastItemRowLook(nameMedium = true, nameAccent = true, alpha = 1f), checked)
        assertEquals(PastItemRowLook(nameMedium = false, nameAccent = false, alpha = 1f), unchecked)
    }

    @Test
    fun anUncheckedRowBeyondTheLimitIsDrawnAt038() {
        assertEquals(0.38f, pastItemRowLook(row(checked = false, enabled = false)).alpha)
        assertEquals(1f, pastItemRowLook(row(checked = true, enabled = true)).alpha)
    }
}
