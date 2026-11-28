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
        assertEquals(12.dp, TEAL_FINANCE_MONTH_LIST_GAP)
        // Frame 102:2: the table card ends at 463 and the first record card starts at 504.
        assertEquals(41.dp, TEAL_FINANCE_MONTH_LIST_GAP + TEAL_FINANCE_MONTH_LABEL_HEIGHT + TEAL_FINANCE_MONTH_LIST_GAP)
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

    // ---- the list, the record card, the table, and the switcher (Figma metadata of frame 102:186) ----

    @Test
    fun theListHas16AroundItsItemsAnd12BetweenThem() {
        // Content x 16, switcher y 16; switcher ends at 56, the first table starts at 68.
        assertEquals(16.dp, TEAL_FINANCE_MONTH_LIST_PADDING)
        assertEquals(68.dp, TEAL_FINANCE_MONTH_LIST_PADDING + TEAL_FINANCE_MONTH_SWITCHER_HEIGHT + TEAL_FINANCE_MONTH_LIST_GAP)
    }

    @Test
    fun theRecordCardHas17ToTheTextOnEachSideAnd12BetweenTheSummaryAndTheAmounts() {
        // Card 358 wide: summary x 17, amount column ends at 341 (358 - 17); summary 195 + 12 + amount column 117 = 324.
        assertEquals(17.dp, TEAL_FINANCE_MONTH_RECORD_PADDING_HORIZONTAL)
        assertEquals(13.dp, TEAL_FINANCE_MONTH_RECORD_PADDING_VERTICAL)
        assertEquals(12.dp, TEAL_FINANCE_MONTH_RECORD_COLUMN_GAP)
        assertEquals(358.dp, TEAL_FINANCE_MONTH_RECORD_PADDING_HORIZONTAL * 2 + 195.dp + TEAL_FINANCE_MONTH_RECORD_COLUMN_GAP + 117.dp)
    }

    @Test
    fun theTagsOfACardAre6ApartAndTheAmountLinesAre2Apart() {
        // Tag 支出 0..42, tag 明細 3 starts at 48; amount 0..22, TWD value starts at 24 (transfer amount in: 24..43).
        assertEquals(6.dp, TEAL_FINANCE_MONTH_TAG_GAP)
        assertEquals(2.dp, TEAL_FINANCE_MONTH_AMOUNT_GAP)
        assertEquals(22.dp, TEAL_FINANCE_MONTH_AMOUNT_LINE)
        assertEquals(19.dp, TEAL_FINANCE_MONTH_TRANSFER_IN_LINE)
        assertEquals(41.dp, TEAL_FINANCE_MONTH_AMOUNT_LINE + TEAL_FINANCE_MONTH_AMOUNT_GAP + TEAL_FINANCE_MONTH_SUMMARY_LINE)
        assertEquals(43.dp, TEAL_FINANCE_MONTH_AMOUNT_LINE + TEAL_FINANCE_MONTH_AMOUNT_GAP + TEAL_FINANCE_MONTH_TRANSFER_IN_LINE)
    }

    @Test
    fun aCardWithATitleOfTwoLinesIs19Higher() {
        // Card 玉山銀行活存帳戶 → 美元活存帳戶: title 38 high, card 130 = 111 + 19.
        assertEquals(130.dp, tealFinanceMonthRecordCardHeight(summaryLines = 2) + TEAL_FINANCE_MONTH_TITLE_LINE)
    }

    @Test
    fun theCategoryColumnOfATableIs196OfTheRow324() {
        assertEquals(196.dp, TEAL_FINANCE_MONTH_TABLE_LABEL_WIDTH)
        assertEquals(324.dp, TEAL_FINANCE_MONTH_TABLE_ROW_WIDTH)
        assertEquals(196f / 324f, tealFinanceMonthTableLabelShare())
    }

    @Test
    fun theSwitcherIs118By40WithTheIconsOf20At5FromEachEdge() {
        assertEquals(40.dp, TEAL_FINANCE_MONTH_SWITCHER_HEIGHT)
        assertEquals(118.dp, TEAL_FINANCE_MONTH_SWITCHER_MIN_WIDTH)
        assertEquals(20.dp, TEAL_FINANCE_MONTH_SWITCHER_ICON)
        assertEquals(24.dp, TEAL_FINANCE_MONTH_SWITCHER_ARROW_WIDTH)
        assertEquals(19.dp, TEAL_FINANCE_MONTH_SWITCHER_TEXT_LINE)
        // chevron_left x 5, chevron_right x 93 (118 - 93 - 20 = 5): the padding and half of the free width of the arrow box.
        assertEquals(3.dp, tealFinanceMonthSwitcherPadding())
        assertEquals(5.dp, tealFinanceMonthSwitcherPadding() + (TEAL_FINANCE_MONTH_SWITCHER_ARROW_WIDTH - TEAL_FINANCE_MONTH_SWITCHER_ICON) / 2)
    }

    @Test
    fun theOutlineOfATagIs1Wide() {
        assertEquals(1.dp, TEAL_FINANCE_OUTLINE_TAG_BORDER)
    }

    @Test
    fun theCornerOfATagIs8() {
        assertEquals(androidx.compose.foundation.shape.RoundedCornerShape(8.dp), TealFinanceShapes.extraSmall)
    }
}
