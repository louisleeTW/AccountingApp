package com.accountingapp.app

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

        val page = check("typical", tight = tight)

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
            // The sizes that `RecurringListScreen` draws at font scale 1.0: the button is as wide as the content and 40 high; a card is
            // 182 high and the cards are 12 apart.
            assertEquals(phone.widthDp - 32f, page.control("新增週期紀錄").rect.width)
            assertEquals(40f, page.control("新增週期紀錄").rect.height)
            assertEquals(194f, page.textsOf("轉帳").first().laidOut.top - page.textsOf("支出").first().laidOut.top)
        }
    }

    @Test
    fun withTheLongestNamesAndAmountsAValueEndsWithAnEllipsisAndTheActionsStayOnTheCard() {
        seed { seedLongest(it, today) }
        openList()

        // A value of a detail row (account, category, note) takes one line and ends with an ellipsis.
        check("longest", Allowed(ellipsis = Longest.ACCOUNT_NAMES + setOf(Longest.EXPENSE, Longest.NOTE, "${Longest.ACCOUNT_A} → *")), tight)
    }

    @Test
    fun theDeleteDialogShowsItsTextAndButtonsWhole() {
        seed { seedLongest(it, today) }
        openList()
        tap("刪除")
        waitFor("確認")

        val page = check(
            "delete dialog",
            Allowed(ellipsis = Longest.ACCOUNT_NAMES + setOf(Longest.EXPENSE, Longest.NOTE, "${Longest.ACCOUNT_A} → *"), wraps = setOf("是否確認刪除*")),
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
