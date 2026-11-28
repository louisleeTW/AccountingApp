package com.accountingapp.app

import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.performClick
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The 帳戶 page as a phone draws it (frames 24:6 to 24:177, 70:2, 70:113 of `AccountListScreen`): the row with the toggle 顯示已封存 and the button 新增帳戶,
 * the account cards with their action buttons, and the dialog 封存.
 */
class AccountListLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("帳戶", "顯示已封存", "新增帳戶", "編輯", "封存", "還原") + BOTTOM_BAR

    private fun openList() {
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
    }

    private fun showArchived() {
        compose.onNode(isToggleable()).performClick()
        settle()
    }

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedTypical(it, today) }
        openList()
        showArchived()

        val page = check("typical", tight = tight)

        // One row; with the largest font the button is on a second line under the toggle.
        if (!largestFont) assertOneRow("page action row", page.text("顯示已封存").laidOut, page.control("新增帳戶").rect)
        assertOneRow("card actions", page.controlsOf("編輯").first().rect, page.controlsOf("封存").first().rect)
        if (designFont) {
            // Frames 24:11, 24:17, 70:2: the button is 130 x 40; a TWD card is 102 high, a foreign card 125, and the cards are 12 apart.
            assertEquals(130f, page.control("新增帳戶").rect.width)
            assertEquals(40f, page.control("新增帳戶").rect.height)
            assertEquals(114f, page.text("現金").laidOut.top - page.text("定存一年期").laidOut.top)
            assertEquals(137f, page.text("薪資帳戶").laidOut.top - page.text("美元帳戶").laidOut.top)
        }
    }

    @Test
    fun withTheLongestNamesAndAmountsANameEndsWithAnEllipsisAndTheActionsStayOnTheCard() {
        seed { seedLongest(it, today) }
        openList()
        showArchived()

        // A name takes one line and ends with an ellipsis (`AccountNameRow`); the summary of a fixed deposit may take a second line.
        check("longest", Allowed(ellipsis = Longest.ACCOUNT_NAMES, wraps = setOf("定存 · *")), tight)
    }

    @Test
    fun theArchiveDialogShowsItsTextAndButtonsWhole() {
        seed { seedLongest(it, today) }
        openList()
        tap("封存")
        waitFor("確認")
        settle()

        val page = check("archive dialog", Allowed(ellipsis = Longest.ACCOUNT_NAMES, wraps = setOf("是否確認封存此帳戶*", "定存 · *")), setOf("封存", "取消", "確認"), top = true)

        if (!largestFont) assertOneRow("dialog buttons", page.control("取消").rect, page.control("確認").rect)
    }

    @Test
    fun withoutAnAccountTheEmptyCardShowsItsTextWhole() {
        openList()

        check("empty", Allowed(wraps = setOf("尚無帳戶*")), tight)
    }
}
