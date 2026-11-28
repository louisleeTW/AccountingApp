package com.accountingapp.app

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The pages 新增收支紀錄 and 編輯收支紀錄 as a phone draws them (the frames that `TransactionFormScreen` and `RecordItemsAndStore.kt` name): the type options, the
 * fields, the store block, the line items, the button row and the dialogs. `RecordFormSheetsLayoutTest` checks the sheets.
 */
class RecordFormLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf(
        "新增收支紀錄", "編輯收支紀錄", "返回", "週期", "類型 *", "支出", "收入", "轉帳", "取得匯率", "從過去品項帶入", "新增明細項目", "刪除", "取消", "儲存",
    )

    /** A message under a field (an error or a hint) and a banner may take more than one line. */
    private val messages = setOf("*。", "1 USD = *")

    private fun openAddForm() {
        open()
        tap("新增紀錄")
        waitFor("新增收支紀錄")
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
    fun withoutAnAccountOrACategoryTheHintsAndTheirLinksShowWhole() {
        seedWithoutEnabledExpenseCategories()
        openAddForm()
        // The layout case is the hint and its two links: without them on the screen the test checks another screen state.
        waitFor("尚無可用分類，請先新增分類。")
        waitFor("前往新增分類")
        waitFor("前往新增帳戶")

        check("no options", Allowed(wraps = messages), tight + setOf("前往新增帳戶", "前往新增分類"))
    }

    @Test
    fun anExpenseWithTheLongestNamesAndItemsShowsEveryFieldWhole() {
        seed { seedLongest(it, today) }
        openAddForm()
        pick("帳戶 *", Longest.ACCOUNT_A)
        pick("分類 *", Longest.EXPENSE)
        pick("商店", Longest.STORE)
        tap("新增明細項目")
        type("品項名稱 *", Longest.ITEM)
        type("單價 *", "999999")
        type("數量 *", "999")
        type("折扣", "999999")
        type("整單折扣", "999999")
        type("備註", Longest.NOTE)

        // The value of a pick field (account, category, store) and the name of an item may take a second line.
        check("longest expense", Allowed(wraps = messages + setOf(Longest.ACCOUNT_A, Longest.EXPENSE, Longest.STORE)), tight)
    }

    @Test
    fun aForeignExpenseShowsTheRateFieldsAndTheFetchButtonWhole() {
        seed { seedTypical(it, today) }
        openAddForm()
        pick("帳戶 *", "美元帳戶")
        type("金額 *", "9999999.99")
        type("匯率 *", "32.123456")

        check("foreign expense", Allowed(wraps = messages), tight)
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
    fun theMessagesOfWrongValuesShowWhole() {
        seed { seedTypical(it, today) }
        openAddForm()
        pick("帳戶 *", "美元帳戶")
        type("金額 *", "1.234")
        type("匯率 *", "0")
        tap("新增明細項目")
        type("數量 *", "0")
        type("折扣", "5")
        type("備註", Longest.NOTE + "超過")

        check("wrong values", Allowed(wraps = messages), tight)
    }

    @Test
    fun theEditFormShowsThreeButtonsOnOneRowAndTheDeleteDialogWhole() {
        seed { seedTypical(it, today) }
        open()
        tab("月份")
        waitFor("紀錄清單")
        settle()
        tap("薪資帳戶 → 美元帳戶")
        waitFor("編輯收支紀錄")
        waitFor("刪除")
        settle()

        val page = check("edit", Allowed(wraps = messages), tight)

        assertOneRow("button row", page.control("刪除").rect, page.control("取消").rect, page.control("儲存").rect)

        tap("刪除")
        waitFor("確認")
        val dialog = check("delete dialog", Allowed(wraps = messages + "是否確認刪除*"), setOf("刪除", "取消", "確認"), top = true)
        if (!largestFont) assertOneRow("dialog buttons", dialog.topControl("取消").rect, dialog.topControl("確認").rect)
    }

    @Test
    fun theEditFormOfARecordOfARecurringRuleShowsTheMarkOnTheTitleRow() {
        seed { s ->
            val seeded = seedTypical(s, today)
            // A rule that was made on the first day of this month, and starts on that day, has a record of that day after the catch-up.
            val start = CalendarDate(today.year, today.month, 1)
            s.recurring.create(
                RecurringRuleDraft(
                    TransactionType.EXPENSE, 18_500, seeded.salary, categoryId = seeded.transport,
                    period = RecurringPeriod.YEARLY, startDate = start, note = "機車強制險",
                ),
                today = start,
            )
            s.recurring.catchUp(today)
        }
        open()
        tab("月份")
        waitFor("紀錄清單")
        settle()
        tap("交通", index = 0)
        waitFor("編輯收支紀錄")
        waitFor("週期")
        settle()

        val page = check("edit recurring record", Allowed(wraps = messages), tight)

        // One row; with the largest font the mark is on a second line under the title.
        if (!largestFont) assertOneRow("title row", page.control("返回").rect, page.text("編輯收支紀錄").laidOut, page.text("週期").laidOut)
        assertOneRow("back button and title", page.control("返回").rect, page.text("編輯收支紀錄").laidOut)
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

    @Test
    fun theDialogOfTheSwitchToATransferShowsItsTextAndButtonsWhole() {
        seed { seedTypical(it, today) }
        openAddForm()
        pick("帳戶 *", "薪資帳戶")
        pick("商店", "全聯福利中心")
        tap("轉帳")
        waitFor("切換為轉帳")

        val dialog = check("switch dialog", Allowed(wraps = messages + "切換為轉帳後*"), setOf("切換為轉帳", "取消", "確認"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", dialog.topControl("取消").rect, dialog.topControl("確認").rect)
    }

    @Test
    fun theDialogOfTheMinimumBalanceWithTheLongestNamesShowsItsLinesAndButtonsWhole() {
        seed { seedLongest(it, today) }
        openAddForm()
        pick("帳戶 *", Longest.ACCOUNT_A)
        pick("分類 *", Longest.EXPENSE)
        type("金額 *", "999999999")
        tap("儲存")
        waitFor("餘額低於存款下限")

        // A line of the dialog (account, balance, minimum balance) wraps.
        val dialog = check(
            "minimum balance dialog",
            Allowed(wraps = messages + setOf("儲存後*", "${Longest.ACCOUNT_A}*", Longest.EXPENSE)),
            // The title of the dialog has eight characters: with the largest font it takes two lines of the dialog width.
            setOf("返回修改", "仍要儲存"),
            top = true,
        )

        if (!largestFont) assertOneRow("dialog buttons", dialog.control("返回修改").rect, dialog.control("仍要儲存").rect)
    }
}
