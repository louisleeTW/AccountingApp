package com.accountingapp.app

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.category.CategoryType
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The 預算 page with the rows of stage 4 as a phone draws it (frames `stage-4 預算 手續費、刷卡與對帳調整計入`, `stage-4 預算 固定分類未設預算 不設限`):
 * the fixed categories 手續費 and 對帳調整 in the table 分類預算, the rows without a budget (不設限), the overspent rows with a negative
 * remaining amount, and the used amounts that count the card records and the fees. `BudgetLayoutTest` checks the page of stage 3.
 */
class BudgetStage4LayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val month = "%d/%02d".format(today.year, today.month)
    private val tight = setOf("預算", month, "上個月", "下個月", "帳戶預算", "分類預算", "已用金額", "剩餘金額", "手續費", "對帳調整") + BOTTOM_BAR

    private fun openBudget() {
        open()
        tab("預算")
        waitFor("帳戶預算")
        settle()
    }

    @Test
    fun withCardRecordsAFeeAndBudgetsOnTheFixedCategoriesNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { s ->
            seedStage4Typical(s, today)
            val fixed = s.categories.list(CategoryType.EXPENSE).filter { it.fixed }
            // The fee of 15 is over the budget of 10: the row of 手續費 is overspent. 對帳調整 keeps no budget (不設限).
            s.budgets.setAmount(BudgetTarget.category(fixed.first { it.name == "手續費" }.id), YearMonth(today.year, today.month), 10)
        }
        openBudget()

        val page = check("typical", tight = tight)

        assertTrue(page.texts.any { it.text == "帳戶預算" }, "the page shows its tables")
    }

    @Test
    fun withTheLargestOverspentAmountsEveryAmountShowsWholeAndANameEndsWithAnEllipsis() {
        seed { s ->
            val ids = seedStage4Longest(s, today)
            val month = YearMonth(today.year, today.month)
            // A budget of 1 with the largest expenses: the remaining amount is negative with ten digits.
            s.budgets.setAmount(BudgetTarget.account(ids.base.a), month, 1)
            s.budgets.setAmount(BudgetTarget.category(ids.base.expense), month, 1)
            val fee = s.categories.list(CategoryType.EXPENSE).first { it.fixed && it.name == "手續費" }
            s.budgets.setAmount(BudgetTarget.category(fee.id), month, 1)
        }
        openBudget()

        val page = check("longest overspent", Allowed(ellipsis = Longest.ACCOUNT_NAMES + setOf(Longest.EXPENSE, Longest.EXPENSE_2)), tight)

        // The page draws its amounts without the currency sign: every text with a digit is an amount (or the month), and none is cut.
        val amounts = page.texts.filter { text -> text.text.any { it.isDigit() } }
        assertTrue(amounts.any { it.text.contains("999,999,99") }, "the largest amounts show. Texts: ${page.texts.map { it.text }}")
        for (amount in amounts) assertTrue(!amount.cut && amount.lines == 1, "the amount [${amount.text}] shows whole on one line: $amount")
    }

    @Test
    fun theDialogOfAFixedCategoryWithABudgetShowsItsFieldsAndButtonsWhole() {
        seed { s ->
            seedStage4Typical(s, today)
            val fee = s.categories.list(CategoryType.EXPENSE).first { it.fixed && it.name == "手續費" }
            s.budgets.setAmount(BudgetTarget.category(fee.id), YearMonth(today.year, today.month), 999_999_999)
        }
        openBudget()
        tap("手續費")
        waitFor("預算金額")
        settle()

        val page = check("fixed category dialog", Allowed(wraps = setOf("手續費*", "此變更也會套用到*")), setOf("預算金額", "不設限", "取消", "儲存"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("儲存").rect)
    }
}
