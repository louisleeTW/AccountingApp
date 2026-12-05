package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The card page with the largest values as a phone draws it (frames 198:29 to 199:900 of `CardScreens.kt`): the largest unpaid amount with
 * 本期應繳, 未出帳 and the due date, an overpaid card (溢繳), and the record cards of a card expense, a foreign card expense, a card refund
 * and a payment at the largest amounts with the longest notes. `CardPageLayoutTest` checks the page with the amounts of the design.
 */
class CardPageStage4LayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("返回", "信用卡", "編輯", "封存", "還原", "綁定帳戶", "未繳金額", "溢繳", "本期應繳", "未出帳", "繳款", "紀錄清單", "已封存", "消費", "刷退")

    private fun openPage(name: String) {
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
        // The row of the card can be below the window (the list draws only the rows that show): the tap scrolls to it first.
        tap(name)
        waitFor("紀錄清單")
        settle()
    }

    @Test
    fun withTheLargestAmountsEveryAmountOfTheHeaderAndOfTheRecordCardsShowsWhole() {
        seed { seedStage4Longest(it, today) }
        openPage(LongestStage4.CARD_A)

        val page = check(
            "largest",
            // The names end with an ellipsis; the summary of a record card takes up to two lines and then ends with an ellipsis.
            Allowed(ellipsis = setOf(LongestStage4.CARD_A, Longest.ACCOUNT_A, "分類 *"), wraps = setOf("分類 *")),
            // A value of the header takes the width that it needs and its label takes the rest (`CardDetailRow`): beside the largest amount
            // with the largest font the labels 本期應繳 and 未出帳 take a second line, so they are not tight blocks here.
            tight - setOf("本期應繳", "未出帳"),
        )

        for (amount in page.texts.filter { it.text.contains("NT$") || it.text.contains("USD") }) assertTrue(!amount.cut, "the amount [${amount.text}] shows whole: $amount")
    }

    @Test
    fun anOverpaidCardShowsTheLabelAndTheLargestOverpaidAmountWhole() {
        seed { seedStage4Longest(it, today) }
        openPage(LongestStage4.CARD_B)

        val page = check(
            "overpaid",
            Allowed(ellipsis = setOf(LongestStage4.CARD_B, Longest.ACCOUNT_A, "分類 *"), wraps = setOf("分類 *")),
            tight,
        )

        assertTrue(page.texts.any { it.text == "溢繳" }, "the label of an overpaid card shows. Texts: ${page.texts.map { it.text }}")
    }

    @Test
    fun withTheRecordsOfTheDesignTheRefundThePaymentAndTheForeignExpenseShowWhole() {
        seed { seedStage4Typical(it, today) }
        openPage("玉山卡")

        check("typical records", Allowed(wraps = setOf("分類 *")), tight + "玉山卡")
    }
}
