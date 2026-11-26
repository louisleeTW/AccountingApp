package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * The currency code before the amount (週期紀錄-新增編輯.md 欄位說明 金額 and 轉入金額: 外幣帳戶時欄位內金額前顯示幣別代碼). A TWD
 * amount shows no code (frames 110:2, 110:84).
 */
class RecurringFormCurrencyPrefixTest {
    private val f = RuleFormFixture()

    @Test
    fun noAccountChosenShowsNoCodeBeforeTheAmount() {
        val view = f.opened().view()

        assertNull(view.amountPrefix)
        assertNull(view.amountInPrefix)
    }

    @Test
    fun aTwdExpenseShowsNoCodeBeforeTheAmount() {
        val view = f.expenseOn(f.fx.bank).view()

        assertEquals("TWD", view.amountCurrencyCode)
        assertNull(view.amountPrefix)
    }

    @Test
    fun aUsdExpenseShowsUsdBeforeTheAmount() {
        assertEquals("USD", f.expenseOn(f.usd).view().amountPrefix)
    }

    @Test
    fun aJpyExpenseShowsJpyBeforeTheAmount() {
        assertEquals("JPY", f.expenseOn(f.jpy).view().amountPrefix)
    }

    @Test
    fun aTransferFromTwdToUsdShowsNoCodeBeforeTheOutAmountAndUsdBeforeTheAmountIn() {
        val view = f.transferForm(f.fx.bank, f.usd).view()

        assertNull(view.amountPrefix)
        assertEquals("USD", view.amountInPrefix)
    }

    @Test
    fun aTransferFromUsdToTwdShowsUsdBeforeTheOutAmountAndNoCodeBeforeTheAmountIn() {
        val view = f.transferForm(f.usd, f.fx.bank).view()

        assertEquals("USD", view.amountPrefix)
        assertNull(view.amountInPrefix)
    }

    @Test
    fun aTransferInOneForeignCurrencyShowsTheCodeBeforeTheAmountAndHasNoAmountIn() {
        val view = f.transferForm(f.usd, f.usdSavings).view()

        assertEquals("USD", view.amountPrefix)
        assertNull(view.amountInPrefix)
    }

    @Test
    fun theCodeShowsWhileTheAmountIsStillEmptyAndTheAmountStaysEmpty() {
        val expense = f.expenseOn(f.usd, amount = "").view()
        val transfer = f.transferForm(f.fx.bank, f.usd, amount = "").view()

        assertEquals("", expense.form.amountText)
        assertEquals("USD", expense.amountPrefix)
        assertEquals("", transfer.form.amountInText)
        assertEquals("USD", transfer.amountInPrefix)
        assertEquals("請輸入金額", expense.amountPlaceholder)
        assertEquals("請輸入轉入金額", transfer.amountInPlaceholder)
    }
}
