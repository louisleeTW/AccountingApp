package com.accountingapp.app

import com.accountingapp.domain.money.Currency
import com.accountingapp.presentation.currencyOptionLabel
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The pages 新增帳戶 and 編輯帳戶 as a phone draws them (frames 24:862 to 24:1056, 71:2 to 71:323 of `AccountFormScreen`): the fields, the type options, the
 * currency options, the button row, the date dialog of 到期日 and the dialog 捨棄變更.
 */
class AccountFormLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("新增帳戶", "編輯帳戶", "返回", "類型 *", "活存", "定存", "隨身現金", "取消", "儲存")

    /** The longest label of a currency option: the code and the Chinese name of the currency. */
    private val longestCurrency = currencyOptionLabel(Currency.SGD)

    /** A message under a field (an error or a hint) may take more than one line. */
    private val messages = setOf("*。", "單位 *", "選填*")

    private fun openAddForm() {
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
        tap("新增帳戶")
        waitFor("請輸入帳戶名稱")
    }

    @Test
    fun theEmptyAddFormShowsEveryLabelWholeAndTheButtonsOnOneRow() {
        openAddForm()

        val page = check("add", Allowed(wraps = messages), tight)

        // One row; with the largest font the last option is on a second line.
        if (!largestFont) assertOneRow("type options", page.control("活存").rect, page.control("定存").rect, page.control("隨身現金").rect)
        assertOneRow("button row", page.control("取消").rect, page.control("儲存").rect)
        if (designFont) {
            // Frame 24:862: the two buttons are 40 high, as wide as each other, and end 16 above the page bottom.
            assertEquals(page.control("取消").rect.width, page.control("儲存").rect.width)
            assertEquals(40f, page.control("儲存").rect.height)
            assertEquals(phone.heightDp - 16f, page.control("儲存").rect.bottom)
        }
    }

    @Test
    fun theFormOfAForeignFixedDepositShowsEveryFieldWhole() {
        openAddForm()
        tap("定存")
        // The longest label of a currency is the value of the currency field.
        pick("幣別 *", longestCurrency)
        type("名稱 *", Longest.ACCOUNT_USD)
        type("初始餘額 *", "9999999.99")
        type("初始匯率 *", "32.123456")
        type("利率", "12.34")
        type("存款下限", "9999999.99")

        val page = check("foreign fixed deposit", Allowed(wraps = messages), tight + longestCurrency)

        assertOneRow("button row", page.control("取消").rect, page.control("儲存").rect)
    }

    @Test
    fun theMessagesOfWrongValuesShowWhole() {
        openAddForm()
        pick("幣別 *", longestCurrency)
        type("名稱 *", Longest.ACCOUNT_A + "超過")
        type("初始餘額 *", "1.234")
        type("初始匯率 *", "0")
        type("存款下限", "-1")

        check("wrong values", Allowed(wraps = messages), tight)
    }

    @Test
    fun theCurrencyOptionsShowWhole() {
        openAddForm()
        tap("幣別 *")
        compose.waitForIdle()

        // Every option, with the Chinese name of its currency, takes one line.
        check("currency options", Allowed(wraps = messages), Currency.entries.map { currencyOptionLabel(it) }.toSet(), top = true)
    }

    @Test
    fun theDateDialogOfTheMaturityDateShowsItsButtonsWhole() {
        openAddForm()
        tap("定存")
        tap("到期日")
        waitFor("確認")

        // The calendar is the date picker of Material 3: the test checks the buttons of the app under it.
        val page = audit()
        val found = page.findingsOf(setOf("取消", "確認"))
        assertEquals(emptyList(), found, "date dialog on $phone")
        if (!largestFont) assertOneRow("dialog buttons", page.topControl("取消").rect, page.topControl("確認").rect)
    }

    @Test
    fun theEditFormOfTheLongestAccountShowsEveryFieldWhole() {
        seed { seedLongest(it, today) }
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
        tap("編輯")
        waitFor("編輯帳戶")
        settle()

        val page = check("edit", Allowed(wraps = messages), tight)

        assertOneRow("button row", page.control("取消").rect, page.control("儲存").rect)
    }

    @Test
    fun theDiscardDialogShowsItsTextAndButtonsWhole() {
        openAddForm()
        type("名稱 *", "薪資帳戶")
        tap("取消")
        waitFor("捨棄變更")

        val page = check("discard dialog", Allowed(wraps = messages + "尚有未儲存的變更*"), setOf("捨棄變更", "取消", "確認"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.topControl("取消").rect, page.topControl("確認").rect)
    }
}
