package com.accountingapp.presentation

import kotlin.test.Test
import kotlin.test.assertEquals

/** The fixed texts of the month list come from `:shared`, the same as the texts of the rule form (frames of 月份清單). */
class MonthlyScreenTextsTest {
    @Test
    fun theFixedTextsAreTheTextsOfTheFrame() {
        assertEquals("月份清單", MonthlyScreenTexts.TITLE)
        assertEquals("上個月", MonthlyScreenTexts.PREVIOUS)
        assertEquals("下個月", MonthlyScreenTexts.NEXT)
        assertEquals("支出", MonthlyScreenTexts.EXPENSE)
        assertEquals("收入", MonthlyScreenTexts.INCOME)
        assertEquals("分類", MonthlyScreenTexts.CATEGORY_HEADER)
        assertEquals("金額", MonthlyScreenTexts.AMOUNT_HEADER)
        assertEquals("紀錄清單", MonthlyScreenTexts.RECORDS)
    }

    @Test
    fun theItemCountTagIsTheWordAndTheCount() {
        assertEquals("明細 1", MonthlyScreenTexts.itemCountTag("1"))
        assertEquals("明細 12", MonthlyScreenTexts.itemCountTag("12"))
    }

    @Test
    fun theStoreNoteSummaryJoinsStoreAndNoteWithTheMiddleDot() {
        assertEquals("商店 星巴克 · 備註 早餐", MonthlyScreenTexts.storeNoteSummary("星巴克", "早餐"))
        assertEquals("商店 - · 備註 -", MonthlyScreenTexts.storeNoteSummary("-", "-"))
    }
}
