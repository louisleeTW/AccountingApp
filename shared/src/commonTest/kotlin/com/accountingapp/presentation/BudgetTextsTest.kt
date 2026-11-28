package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals

/** The fixed texts of the budget page are the texts of the frames `stage-4 預算 手續費、刷卡與對帳調整計入` and `stage-4 設定預算 Dialog 手續費`. */
class BudgetTextsTest {
    @Test
    fun thePageTitleTheTwoSectionTitlesAndTheMonthButtonsAreTheTextsOfTheFrames() {
        assertEquals("預算", BudgetTexts.TITLE)
        assertEquals("帳戶預算", BudgetTexts.ACCOUNTS)
        assertEquals("分類預算", BudgetTexts.CATEGORIES)
        assertEquals("上個月", BudgetTexts.PREVIOUS_MONTH)
        assertEquals("下個月", BudgetTexts.NEXT_MONTH)
    }

    @Test
    fun theThreeLabelsOfACardAreBudgetUsedAndRemaining() {
        assertEquals(listOf("預算", "已用金額", "剩餘金額"), listOf(BudgetTexts.BUDGET, BudgetTexts.USED, BudgetTexts.REMAINING))
    }

    @Test
    fun theDialogTextsAreTheAmountLabelTheButtonsAndTheSavingLabel() {
        assertEquals("預算金額", BudgetTexts.AMOUNT)
        assertEquals("不設限", BudgetTexts.UNLIMITED)
        assertEquals("取消", BudgetTexts.CANCEL)
        assertEquals("儲存中", BudgetTexts.SAVING)
    }
}
