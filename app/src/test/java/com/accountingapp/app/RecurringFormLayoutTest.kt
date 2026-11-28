package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The pages 新增週期紀錄 and 編輯週期紀錄 as a phone draws them (the frames that `RecurringFormScreen` names in `RecurringScreens.kt`): the type options, the fields,
 * the period options, the hint of an archived account, the button row and the dialog 捨棄變更.
 */
class RecurringFormLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("新增週期紀錄", "編輯週期紀錄", "返回", "類型 *", "支出", "收入", "轉帳", "取得匯率", "取消", "儲存")

    /** A message under a field (an error or a hint) may take more than one line. */
    private val messages = setOf("*。", "此規則在*", "1 USD = *")

    private fun openList() {
        open()
        tap("週期紀錄")
        waitFor("新增週期紀錄")
        settle()
    }

    private fun openAddForm() {
        openList()
        tap("新增週期紀錄")
        waitFor("金額 *")
        settle()
    }

    @Test
    fun theEmptyAddFormShowsEveryLabelWholeAndTheButtonsOnOneRow() {
        seed { seedTypical(it, today) }
        openAddForm()

        val page = check("add", Allowed(wraps = messages), tight)

        if (!largestFont) assertOneRow("type options", page.control("支出").rect, page.control("收入").rect, page.control("轉帳").rect)
        assertOneRow("button row", page.control("取消").rect, page.control("儲存").rect)
        if (designFont) {
            // The button row of a form page (`FormButtonRow`): the two buttons are 40 high, as wide as each other, and end 16 above the page bottom.
            assertEquals(page.control("取消").rect.width, page.control("儲存").rect.width)
            assertEquals(40f, page.control("儲存").rect.height)
            assertEquals(phone.heightDp - 16f, page.control("儲存").rect.bottom)
        }
    }

    @Test
    fun aRuleWithTheLongestNamesShowsEveryFieldWhole() {
        seed { seedLongest(it, today) }
        openAddForm()
        type("金額 *", "999999999")
        pick("帳戶 *", Longest.ACCOUNT_A)
        pick("分類 *", Longest.EXPENSE)
        type("備註", Longest.NOTE)

        // The value of a pick field (account, category) may take a second line.
        check("longest rule", Allowed(wraps = messages + setOf(Longest.ACCOUNT_A, Longest.EXPENSE)), tight)
    }

    @Test
    fun aTransferBetweenTwoCurrenciesShowsBothAmountsAndTheRateWhole() {
        seed { seedTypical(it, today) }
        openAddForm()
        tap("轉帳")
        pick("轉出帳戶 *", "薪資帳戶")
        pick("轉入帳戶 *", "美元帳戶")
        type("轉出金額 *", "999999999")
        type("匯率 *", "32.123456")

        check("transfer", Allowed(wraps = messages), tight)
    }

    @Test
    fun thePeriodOptionsShowWhole() {
        seed { seedTypical(it, today) }
        openAddForm()
        tap("週期 *")
        compose.waitForIdle()

        check("period options", Allowed(wraps = messages), setOf("每日", "每週", "每月", "每年"), top = true)
    }

    @Test
    fun theEditFormOfARuleOfAnArchivedAccountShowsItsHintWhole() {
        seed { s ->
            val seeded = seedLongest(s, today)
            s.accounts.archive(seeded.b)
        }
        openList()
        // The second card is the transfer to the account that is archived now.
        tap("編輯", index = 1)
        waitFor("編輯週期紀錄")
        waitFor("金額 *")
        settle()

        check("edit archived", Allowed(wraps = messages + Longest.ACCOUNT_NAME_STARTS), tight)
    }

    @Test
    fun theDiscardDialogShowsItsTextAndButtonsWhole() {
        seed { seedTypical(it, today) }
        openAddForm()
        type("金額 *", "1280")
        tap("取消")
        waitFor("捨棄變更")

        val dialog = check("discard dialog", Allowed(wraps = messages + "尚有未儲存的變更*"), setOf("捨棄變更", "取消", "確認"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", dialog.topControl("取消").rect, dialog.topControl("確認").rect)
    }
}
