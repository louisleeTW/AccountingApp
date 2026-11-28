package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The 預算 page as a phone draws it (the frames that `BudgetScreen.kt` names, 19:43 to 19:578): the month switcher, the sections 帳戶預算 and 分類預算 with a card for each
 * account and category, and the dialog that sets a budget.
 */
class BudgetLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val month = "%d/%02d".format(today.year, today.month)
    private val tight = setOf("預算", month, "上個月", "下個月", "帳戶預算", "分類預算", "已用金額", "剩餘金額") + BOTTOM_BAR

    private fun openBudget() {
        open()
        tab("預算")
        waitFor("帳戶預算")
        settle()
    }

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedTypical(it, today) }
        openBudget()

        val page = check("typical", tight = tight)

        assertOneRow("month switcher", page.control("上個月").rect, page.text(month).laidOut, page.control("下個月").rect)
        val labels = page.textsOf("預算").first { it.fontPx < 20f * phone.fontScale && it.laidOut.top > 150f }
        assertOneRow("summary columns", labels.laidOut, page.textsOf("已用金額").first().laidOut, page.textsOf("剩餘金額").first().laidOut)
        if (designFont) {
            // Frames 19:43, 19:57: a card without a progress bar is 117 high; the cards are 16 apart.
            assertEquals(133f, page.text("現金").laidOut.top - page.text("定存一年期").laidOut.top)
        }
    }

    @Test
    fun withTheLongestNamesAndAmountsANameEndsWithAnEllipsisAndEveryAmountShowsWhole() {
        seed { seedLongest(it, today) }
        openBudget()

        // The name of a card takes one line and ends with an ellipsis. An amount must show whole: a cut amount reads as another amount.
        check("longest", Allowed(ellipsis = Longest.ACCOUNT_NAMES + setOf(Longest.EXPENSE, Longest.EXPENSE_2)), tight)
    }

    @Test
    fun theDialogThatSetsABudgetShowsItsFieldsAndButtonsWhole() {
        seed { seedLongest(it, today) }
        openBudget()
        // A tap on a card opens the dialog: the first card is the one of an account.
        tap(audit().texts.first { it.text in Longest.ACCOUNT_NAMES }.text)
        waitFor("預算金額")
        settle()

        val page = check(
            "set dialog",
            // The line of the dialog with the name and the month, and the note under the field, may take a second line.
            Allowed(
                ellipsis = Longest.ACCOUNT_NAMES + setOf(Longest.EXPENSE, Longest.EXPENSE_2),
                wraps = Longest.ACCOUNT_NAME_STARTS + "此變更也會套用到*",
            ),
            setOf("預算金額", "不設限", "取消", "儲存"),
            top = true,
        )

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("儲存").rect)
    }
}
