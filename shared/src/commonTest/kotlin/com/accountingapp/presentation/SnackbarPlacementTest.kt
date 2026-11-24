package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals

class SnackbarPlacementTest {
    private val tabPages = listOf(PageKind.Home, PageKind.AccountList, PageKind.CategoryList, PageKind.MonthList, PageKind.Budget)

    @Test
    fun theSnackbarHasASideMarginOf16() {
        assertEquals(16, SNACKBAR_SIDE_MARGIN_DP)
    }

    @Test
    fun aTabPageDrawsTheStandardSnackbar16AboveTheBottomNavigationBar() {
        for (page in tabPages) {
            val placement = snackbarPlacement(page)

            assertEquals(SnackbarStyle.STANDARD, placement.style, page.name)
            assertEquals(16, placement.bottomOffsetDp, page.name)
        }
    }

    @Test
    fun theRecordFormDrawsTheStandardSnackbar96AboveTheBottom() {
        val placement = snackbarPlacement(PageKind.RecordForm)

        assertEquals(SnackbarStyle.STANDARD, placement.style)
        assertEquals(96, placement.bottomOffsetDp)
    }

    @Test
    fun theAccountFormDrawsTheStandardSnackbar16AboveTheBottom() {
        val placement = snackbarPlacement(PageKind.AccountForm)

        assertEquals(SnackbarStyle.STANDARD, placement.style)
        assertEquals(16, placement.bottomOffsetDp)
    }

    @Test
    fun theRecurringRuleListDrawsTheRecurringSnackbar16AboveTheBottom() {
        val placement = snackbarPlacement(PageKind.RecurringList)

        assertEquals(SnackbarStyle.RECURRING, placement.style)
        assertEquals(16, placement.bottomOffsetDp)
    }

    @Test
    fun theRecurringRuleFormDrawsTheRecurringSnackbar72AboveTheBottomAboveTheButtonRow() {
        val placement = snackbarPlacement(PageKind.RecurringForm)

        assertEquals(SnackbarStyle.RECURRING, placement.style)
        assertEquals(72, placement.bottomOffsetDp)
    }

    @Test
    fun everyPageHasAPlacement() {
        for (page in PageKind.entries) {
            assertEquals(true, snackbarPlacement(page).bottomOffsetDp > 0, page.name)
        }
    }
}
