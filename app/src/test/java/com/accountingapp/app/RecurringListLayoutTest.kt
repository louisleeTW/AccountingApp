package com.accountingapp.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 週期紀錄 page as a phone draws it (the frames that `RecurringListScreen` names in `RecurringScreens.kt`): the button 新增週期紀錄, the rule cards with the state tag,
 * the action buttons and the detail rows, and the dialog 刪除.
 */
class RecurringListLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("週期紀錄", "返回", "新增週期紀錄", "編輯", "暫停", "恢復", "刪除", "啟用中", "暫停中", "帳戶", "分類", "週期", "起始日", "說明")

    private fun openList() {
        open()
        tap("週期紀錄")
        waitFor("新增週期紀錄")
        settle()
    }

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedTypical(it, today) }
        openList()

        check("typical", tight = tight)
        // Since stage 4 the totals and the charts are above the cards, so the cards are below the first window: the page scrolls to the second card
        // (the list draws only the rows that show) before the sizes of the cards are read.
        val list = compose.onAllNodes(hasScrollToNodeAction()).onLast()
        list.performScrollToNode(hasText("轉帳"))
        // The list shows its item at the top edge: the first card is above it, so the list scrolls back by the card and the gap.
        compose.runOnUiThread { list.fetchSemanticsNode().config[SemanticsActions.ScrollBy].action?.invoke(0f, -260f) }
        compose.waitForIdle()
        val page = audit()

        // The type, the amount and the state tag are on one row; the action buttons are one above the other at the end of the card.
        val edit = page.controlsOf("編輯").first().rect
        val pause = page.controlsOf("暫停").first().rect
        val delete = page.controlsOf("刪除").first().rect
        // With the largest font the state tag is on a second line of the title row.
        if (!largestFont) assertOneRow("card title row", page.textsOf("支出").first().laidOut, page.text("USD 10.99").laidOut, page.textsOf("啟用中").first().laidOut, edit)
        assertEquals(edit.left, pause.left)
        assertEquals(edit.left, delete.left)
        assertTrue(edit.bottom <= pause.top && pause.bottom <= delete.top, "the action buttons are one above the other")
        assertOneRow("detail row", page.textsOf("帳戶").first().laidOut, page.textsOf("美元帳戶").first().laidOut)
        if (designFont) {
            // The sizes that `RecurringListScreen` draws at font scale 1.0: the button is as wide as the content and 40 high; a card with one reason
            // line is 203 high since stage 4 (the row 備註 of 25 is new; 178 before) and the cards are 16 apart, so the next card is 219 below.
            assertEquals(phone.widthDp - 32f, page.control("新增週期紀錄").rect.width)
            assertEquals(40f, page.control("新增週期紀錄").rect.height)
            assertEquals(219f, page.textsOf("轉帳").first().laidOut.top - page.textsOf("支出").first().laidOut.top)
        }
    }

    @Test
    fun withTheLongestNamesAndAmountsAValueEndsWithAnEllipsisAndTheActionsStayOnTheCard() {
        seed { seedLongest(it, today) }
        openList()

        // A value of a detail row (account, category, note) takes one line and ends with an ellipsis.
        check("longest", Allowed(ellipsis = Longest.ACCOUNT_NAMES + setOf(Longest.EXPENSE, Longest.NOTE, "${Longest.ACCOUNT_A} → *", "${Longest.EXPENSE}（*")), tight)
    }

    /**
     * Taps each bar of the two bar charts and checks the page with its detail ([checkChartDetail]): the detail never lies over the title of its card
     * or over a text, at every phone and font scale; it may lie only over a tap column of the plot, as the frame draws it (node 240:1002). The card
     * comes to the top of the list first, so that its title is on the screen with the detail.
     */
    private fun checkEveryBarDetail(case: String, allowed: Allowed) {
        // Each bar with the ASCII name of its case, for the file of the report.
        val charts = listOf(
            RecurringListTexts.MONTHLY_BARS to listOf("每月收入" to "monthly-income", "每月支出" to "monthly-expense"),
            RecurringListTexts.YEARLY_BARS to listOf("每年收入" to "yearly-income", "每年支出" to "yearly-expense"),
        )
        for ((title, bars) in charts) {
            for ((bar, name) in bars) {
                compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText(title))
                compose.waitForIdle()
                tap(bar)
                settle()
                val detail = audit().texts.firstOrNull { it.text.startsWith("$bar NT$") }?.text
                    ?: error("No detail of [$bar] on $phone. Texts: ${audit().texts.map { it.text }}")
                checkChartDetail("$case $name", allowed, tight, detail)
            }
        }
    }

    @Test
    fun aTapOnABarWithTheDataOfTheDesignShowsItsDetailClearOfTheTitleAndOfEveryText() {
        seed { seedTypical(it, today) }
        openList()

        checkEveryBarDetail("bar-detail", Allowed())
    }

    @Test
    fun aTapOnABarWithTheLongestDataShowsItsDetailClearOfTheTitleAndOfEveryText() {
        seed { seedLongest(it, today) }
        openList()

        checkEveryBarDetail("bar-detail-longest", Allowed(ellipsis = Longest.ACCOUNT_NAMES + setOf(Longest.EXPENSE, Longest.NOTE, "${Longest.ACCOUNT_A} → *", "${Longest.EXPENSE}（*")))
    }

    @Test
    fun theDeleteDialogShowsItsTextAndButtonsWhole() {
        seed { seedLongest(it, today) }
        openList()
        tap("刪除")
        waitFor("確認")

        val page = check(
            "delete dialog",
            Allowed(ellipsis = Longest.ACCOUNT_NAMES + setOf(Longest.EXPENSE, Longest.NOTE, "${Longest.ACCOUNT_A} → *", "${Longest.EXPENSE}（*"), wraps = setOf("是否確認刪除*")),
            setOf("刪除", "取消", "確認"),
            top = true,
        )

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("確認").rect)
    }

    @Test
    fun withoutARuleTheEmptyTextShowsWhole() {
        open()
        tap("週期紀錄")
        waitFor("新增週期紀錄")
        settle()

        check("empty", Allowed(wraps = setOf("尚無週期紀錄*")), tight)
    }
}
