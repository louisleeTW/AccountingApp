package com.accountingapp.app

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToNode
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The list view of the 月份 page with the rows of stage 4 as a phone draws it (`MonthRecordCardView` of `RecordScreens.kt`): a card expense,
 * a foreign card expense, a card refund, a payment, a transfer with a fee, and the fixed categories in the table of the month.
 * `MonthListLayoutTest` checks the page with the records of stage 3 and the chart view.
 */
class MonthListStage4LayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val month = "%d/%02d".format(today.year, today.month)
    private val tight = setOf("月份清單", month, "上個月", "下個月", "清單", "圖表", "繳款", "手續費") + BOTTOM_BAR

    private fun openMonth() {
        open()
        tab("月份")
        waitFor("月份清單")
        settle()
    }

    @Test
    fun withTheCardRecordsThePaymentAndTheFeeAtTheLengthsOfTheDesignNoTextIsCutAndNoPartsOverlap() {
        seed { seedStage4Typical(it, today) }
        openMonth()

        // The title of a transfer and the line of the store and the note wrap by whole lines when they do not fit, as on the stage-3 page.
        check("typical", Allowed(wraps = setOf("薪資帳戶 → 美元帳戶", "薪資帳戶 → 現金", "商店 *")), tight)

        // The list draws only the rows that show: the payment row comes into the window before it is read.
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("繳款"))
        compose.waitForIdle()
        assertTrue(audit().texts.any { it.text == "繳款" }, "the payment row shows. Texts: ${audit().texts.map { it.text }}")
    }

    @Test
    fun withTheLongestNamesAndTheLargestAmountsEveryAmountShowsWholeAndNoPartsOverlap() {
        seed { seedStage4Longest(it, today) }
        openMonth()

        val page = check(
            "longest",
            Allowed(
                wraps = setOf(
                    "${Longest.ACCOUNT_A} → *", Longest.EXPENSE, Longest.EXPENSE_2, Longest.INCOME, "商店 *", Longest.ACCOUNT_A, Longest.ACCOUNT_B, Longest.ACCOUNT_USD,
                    "${Longest.ACCOUNT_A}*", "${LongestStage4.CARD_A}*", "${LongestStage4.CARD_B}*",
                ),
                ellipsis = setOf(Longest.EXPENSE, Longest.EXPENSE_2, Longest.INCOME),
            ),
            tight,
        )

        for (amount in page.texts.filter { it.text.contains("NT$") || it.text.contains("USD") }) {
            assertTrue(!amount.cut, "the amount [${amount.text}] shows whole: $amount")
        }
    }
}
