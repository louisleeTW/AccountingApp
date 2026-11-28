package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals

/** The fixed labels and placeholders of the rule form come from `:shared`, the same as the currency texts (frames of 週期紀錄-新增編輯). */
class RecurringFormFixedTextsTest {
    private val f = RuleFormFixture()

    @Test
    fun theViewHoldsTheLabelAndPlaceholderOfEveryFixedField() {
        val view = f.expenseOn(f.fx.bank).view()

        assertEquals("類型 *", view.typeLabel)
        assertEquals("轉入帳戶 *", view.toAccountLabel)
        assertEquals("請選擇轉入帳戶", view.toAccountPlaceholder)
        assertEquals("分類 *", view.categoryLabel)
        assertEquals("請選擇分類", view.categoryPlaceholder)
        assertEquals("週期 *", view.periodLabel)
        assertEquals("請選擇週期", view.periodPlaceholder)
        assertEquals("起始日 *", view.startDateLabel)
        assertEquals("請選擇起始日", view.startDatePlaceholder)
        assertEquals("備註", view.noteLabel)
        assertEquals("選填備註", view.notePlaceholder)
    }

    @Test
    fun theTextsObjectHoldsTheSameValues() {
        assertEquals("類型 *", RecurringFormTexts.TYPE_LABEL)
        assertEquals("轉入帳戶 *", RecurringFormTexts.TO_ACCOUNT_LABEL)
        assertEquals("請選擇轉入帳戶", RecurringFormTexts.TO_ACCOUNT_PLACEHOLDER)
        assertEquals("分類 *", RecurringFormTexts.CATEGORY_LABEL)
        assertEquals("請選擇分類", RecurringFormTexts.CATEGORY_PLACEHOLDER)
        assertEquals("週期 *", RecurringFormTexts.PERIOD_LABEL)
        assertEquals("請選擇週期", RecurringFormTexts.PERIOD_PLACEHOLDER)
        assertEquals("起始日 *", RecurringFormTexts.START_DATE_LABEL)
        assertEquals("請選擇起始日", RecurringFormTexts.START_DATE_PLACEHOLDER)
        assertEquals("備註", RecurringFormTexts.NOTE_LABEL)
        assertEquals("選填備註", RecurringFormTexts.NOTE_PLACEHOLDER)
    }
}
