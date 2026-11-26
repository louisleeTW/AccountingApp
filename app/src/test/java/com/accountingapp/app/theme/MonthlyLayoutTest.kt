package com.accountingapp.app.theme

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The sizes of the month list and of its outline tags, taken from the frames `stage-3 月份清單 ...` (102:2, 102:186). Figma metadata
 * of frame 102:2 (get_metadata): record card 358 x 132; category table 支出 358 x 178 and 收入 358 x 149; the label 紀錄清單 17 high
 * between a card that ends 12 above it and a card that starts 12 below it.
 */
class MonthlyLayoutTest {
    @Test
    fun aRecordCardWithThreeSummaryLinesIs132High() {
        assertEquals(132.dp, tealFinanceMonthRecordCardHeight(summaryLines = 3))
    }

    @Test
    fun aRecordCardOfATransferHasOneSummaryLineLessAndIs111High() {
        assertEquals(111.dp, tealFinanceMonthRecordCardHeight(summaryLines = 2))
    }

    @Test
    fun theCategoryTableWithTwoRowsIs178HighAndWithOneRowIs149High() {
        assertEquals(178.dp, tealFinanceMonthTableCardHeight(categoryRows = 2))
        assertEquals(149.dp, tealFinanceMonthTableCardHeight(categoryRows = 1))
    }

    @Test
    fun theLabelBoxIs17HighAndKeepsTheGapOf12AboveAndBelow() {
        assertEquals(17.dp, TEAL_FINANCE_MONTH_LABEL_HEIGHT)
        // Frame 102:2: the table card ends at 463 and the first record card starts at 504.
        assertEquals(41.dp, 12.dp + TEAL_FINANCE_MONTH_LABEL_HEIGHT + 12.dp)
    }

    @Test
    fun theTextLinesOfTheMonthCardsAreTheLineBoxesOfTheFrame() {
        assertEquals(19.dp, TEAL_FINANCE_MONTH_TITLE_LINE)
        assertEquals(17.dp, TEAL_FINANCE_MONTH_SUMMARY_LINE)
        assertEquals(17.dp, TEAL_FINANCE_MONTH_TABLE_HEADER_LINE)
        assertEquals(19.dp, TEAL_FINANCE_MONTH_TABLE_ROW_LINE)
        assertEquals(4.dp, TEAL_FINANCE_MONTH_RECORD_GAP)
        assertEquals(10.dp, TEAL_FINANCE_MONTH_TABLE_GAP)
    }

    // ---- the outline tag (frame 102:186: 支出 is 42 wide, 明細 3 is 52 wide, 20 high) ----

    @Test
    fun theOutlineTagIs9WideOnEachSideOfTheTextMeasuredFromTheOuterEdge() {
        assertEquals(9.dp, TEAL_FINANCE_OUTLINE_TAG_PADDING_HORIZONTAL)
        assertEquals(42.dp, tealFinanceOutlineTagWidth(textWidth = 24.dp))
        assertEquals(52.dp, tealFinanceOutlineTagWidth(textWidth = 34.dp))
    }

    @Test
    fun theOutlineTagIsAtLeast20HighSoItGrowsWithTheTextAtALargerFontScale() {
        assertEquals(20.dp, TEAL_FINANCE_OUTLINE_TAG_MIN_HEIGHT)
    }

    @Test
    fun theStatusTagOfTheCategoryAndStoreCardsHasTheSizeOfTheOutlineTag() {
        // StatusTag draws an OutlineTag: 54 x 20 for three characters (frame 29:23, 90:49).
        assertEquals(54.dp, tealFinanceOutlineTagWidth(textWidth = 36.dp))
        assertEquals(tealFinanceCategoryTagHeight(), TEAL_FINANCE_OUTLINE_TAG_MIN_HEIGHT)
        assertEquals(TEAL_FINANCE_CATEGORY_TAG_PADDING_HORIZONTAL, TEAL_FINANCE_OUTLINE_TAG_PADDING_HORIZONTAL)
    }
}
