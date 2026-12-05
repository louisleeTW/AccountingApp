package com.accountingapp.app

import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.CardDraft
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The messages of wrong values of the page 繳款 as a phone draws them (`PaymentFormScreen`, the frames 202:584 and the others): the message
 * under the amount and under the note, with the longest card name and the longest account name in the fields. `PaymentFormLayoutTest`
 * checks the form with valid values, its sheets and its dialogs.
 */
class PaymentFormMessagesLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("繳款", "返回", "信用卡", "金額 *", "日期 *", "扣款帳戶 *", "備註", "取消", "儲存")

    /** A message under a field takes the lines that it needs; so does the name of the card or of the account in its field. */
    private val allowed = Allowed(wraps = setOf("*。", LongestStage4.CARD_A, Longest.ACCOUNT_A))

    private fun openAddForm() {
        seed { s ->
            val account = s.accounts.create(Longest.ACCOUNT_A, AccountType.CURRENT, 100_000).id
            s.cards.create(CardDraft(LongestStage4.CARD_A, account, initialUnpaid = Longest.MAX_TWD))
        }
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
        tap(LongestStage4.CARD_A)
        waitFor("紀錄清單")
        settle()
        tap("繳款")
        waitFor("金額 *")
        settleOptions()
    }

    @Test
    fun anAmountOutOfTheRangeAndANoteThatIsTooLongShowTheirMessagesWhole() {
        openAddForm()
        type("金額 *", "9999999999")
        type("備註", Longest.NOTE + "超過")
        // The focus leaves the note, so its message shows too.
        type("金額 *", "9999999999")

        val page = check("out of range", allowed, tight)

        assertTrue(page.texts.any { it.text == "繳款金額需介於 1 與 999,999,999 之間。" }, "the message of the amount shows. Texts: ${page.texts.map { it.text }}")
        assertTrue(page.texts.any { it.text == "備註不可超過 100 字。" }, "the message of the note shows. Texts: ${page.texts.map { it.text }}")
    }

    @Test
    fun anAmountWithDecimalsShowsItsMessageWhole() {
        openAddForm()
        type("金額 *", "1.5")
        type("備註", "上期帳單")

        val page = check("decimals", allowed, tight)

        assertTrue(page.texts.any { it.text == "繳款金額需為整數。" }, "the message of the amount shows. Texts: ${page.texts.map { it.text }}")
    }

    @Test
    fun anEmptyAmountShowsItsMessageWhole() {
        openAddForm()
        type("金額 *", "")
        type("備註", "上期帳單")

        val page = check("empty amount", allowed, tight)

        assertTrue(page.texts.any { it.text == "請輸入繳款金額。" }, "the message of the amount shows. Texts: ${page.texts.map { it.text }}")
    }
}
