package com.accountingapp.app

import com.accountingapp.domain.card.CardDraft
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The card rows of the page 新增收支紀錄 with the longest card names as a phone draws them (`TransactionFormScreen`): the sheet of the field
 * 付款方式, the sheet of the field 消費幣別, the reward in the unit of a points account, a card with no reward rate, and a card
 * refund (the type 收入 with a card). `RecordFormCardLayoutTest` checks these rows with the names of the design.
 */
class RecordFormCardOptionsLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf(
        "新增收支紀錄", "返回", "類型 *", "支出", "收入", "轉帳", "取得匯率", "重新計算", "從過去品項帶入", "新增明細項目", "取消", "儲存",
        "付款方式 *", "消費幣別 *", "回饋 *",
    )

    /** A message under a field (an error or a hint) may take more than one line; so may the value of a pick field with the longest name. */
    private val allowed = Allowed(
        wraps = setOf("*。", "1 USD = *", Longest.ACCOUNT_A, Longest.EXPENSE, Longest.INCOME, LongestStage4.CARD_A, LongestStage4.CARD_B, NO_RATE_CARD),
    )

    private fun seedCards() = seed { s ->
        val ids = seedStage4Longest(s, today)
        s.cards.create(CardDraft(NO_RATE_CARD, ids.base.a))
    }

    private fun openAddFormWithAccount() {
        open()
        tap("新增紀錄")
        waitFor("新增收支紀錄")
        waitFor("金額 *")
        settleOptions()
        pick("帳戶 *", Longest.ACCOUNT_A)
        waitFor("付款方式 *")
        settleOptions()
    }

    @Test
    fun theSheetOfThePaymentMethodsWithTheLongestCardNamesShowsEveryOptionWhole() {
        seedCards()
        openAddFormWithAccount()
        tap("付款方式 *")
        waitFor(LongestStage4.CARD_B)
        settle()

        val sheet = check("payment method sheet", allowed, setOf("帳戶扣款"), top = true)

        // The archived card is no option; the three active cards and 帳戶扣款 are.
        val options = sheet.texts.filter { it.window == sheet.topWindow }.map { it.text }
        assertTrue(options.containsAll(listOf("帳戶扣款", LongestStage4.CARD_A, LongestStage4.CARD_B, NO_RATE_CARD)), "the options show: $options")
        assertTrue(LongestStage4.CARD_ARCHIVED !in options, "an archived card is no option: $options")
        for (name in listOf(LongestStage4.CARD_A, LongestStage4.CARD_B)) assertTrue(!sheet.text(name).cut, "the option [$name] shows whole")
    }

    @Test
    fun aCardExpenseOfTheLongestCardShowsItsRowsWholeAndTheSheetOfTheCurrenciesToo() {
        seedCards()
        openAddFormWithAccount()
        pick("付款方式 *", LongestStage4.CARD_A)
        waitFor("消費幣別 *")
        pick("分類 *", Longest.EXPENSE)
        type("金額 *", "999999999")
        waitFor("回饋 *")
        settleOptions()

        check("longest card expense", allowed, tight)

        tap("消費幣別 *")
        waitFor("USD")
        settle()
        check("currency sheet", allowed, setOf("消費幣別", "新台幣", "USD", "THB"), top = true)
    }

    @Test
    fun aForeignCardExpenseOfTheLongestCardWithTheLargestAmountsShowsEveryFieldWhole() {
        seedCards()
        openAddFormWithAccount()
        pick("付款方式 *", LongestStage4.CARD_A)
        waitFor("消費幣別 *")
        pick("消費幣別 *", "USD")
        waitFor("入帳金額 *")
        pick("分類 *", Longest.EXPENSE)
        type("外幣金額 *", "9999999.99")
        type("匯率 *", "99.99")
        waitFor("回饋 *")
        settleOptions()

        check("longest foreign card expense", allowed, tight + setOf("外幣金額 *", "入帳金額 *"))
    }

    @Test
    fun theRewardOfACardThatPaysPointsShowsItsUnitWhole() {
        seedCards()
        openAddFormWithAccount()
        pick("付款方式 *", LongestStage4.CARD_B)
        waitFor("消費幣別 *")
        pick("分類 *", Longest.EXPENSE)
        type("金額 *", "999999999")
        waitFor("回饋 *")
        settleOptions()

        val page = check("points reward", allowed, tight)

        // The rate of the card is 100 %: the reward is the amount, in the unit of the points account.
        assertTrue(page.texts.any { it.text == LongestStage4.POINTS_UNIT }, "the unit of the reward shows. Texts: ${page.texts.map { it.text }}")
    }

    @Test
    fun aCardWithNoRewardRateShowsItsRowsWholeAndNoRewardRow() {
        seedCards()
        openAddFormWithAccount()
        pick("付款方式 *", NO_RATE_CARD)
        waitFor("消費幣別 *")
        pick("分類 *", Longest.EXPENSE)
        type("金額 *", "999999999")
        settleOptions()

        val page = check("no reward rate", allowed, tight - "回饋 *")

        assertTrue(page.texts.none { it.text == "回饋 *" }, "a card with no reward rate has no reward row")
    }

    @Test
    fun aCardRefundShowsThePaymentMethodAndTheCurrencyWholeAndNoReward() {
        seedCards()
        open()
        tap("新增紀錄")
        waitFor("新增收支紀錄")
        waitFor("金額 *")
        settleOptions()
        tap("收入")
        settleOptions()
        pick("帳戶 *", Longest.ACCOUNT_A)
        waitFor("付款方式 *")
        pick("付款方式 *", LongestStage4.CARD_A)
        waitFor("消費幣別 *")
        pick("分類 *", Longest.INCOME)
        type("金額 *", "999999999")
        settleOptions()

        val page = check("card refund", allowed, tight - "回饋 *")

        assertTrue(page.texts.none { it.text == "回饋 *" }, "a card refund has no reward row")
    }

    private companion object {
        /** A card with no reward rate. */
        const val NO_RATE_CARD = "沒有設定回饋率的信用卡"
    }
}
