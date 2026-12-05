package com.accountingapp.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 帳戶 page with the objects of stage 4 as a phone draws it (frames 212:2, 218:140, 218:281 of `AccountScreens.kt` and `CardScreens.kt`):
 * the buttons 新增帳戶 and 新增信用卡, the card rows under their account (with and without a closing day, overpaid, archived), and the
 * section 點數 with the points accounts. `AccountListLayoutTest` checks the page without these objects, `CardPageLayoutTest` one card row
 * at the lengths of the design.
 */
class AccountListStage4LayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("帳戶", "顯示已封存", "新增帳戶", "新增信用卡", "編輯", "封存", "還原", "點數", "未繳金額", "溢繳", "本期應繳", "未出帳", "已封存") + BOTTOM_BAR

    /**
     * A name takes one line and ends with an ellipsis. The summary of a fixed deposit may take a second line. The balance of a points account
     * with nine digits and a unit of five characters takes a second line on the narrow phone from font scale 1.3 (the unit goes under the
     * number, nothing is cut): the page keeps this design, and the report of this task names it.
     */
    private val longestAllowed = Allowed(
        ellipsis = Longest.ACCOUNT_NAMES + LongestStage4.CARD_NAMES + LongestStage4.POINTS_NAMES,
        wraps = setOf("定存 · *", "* ${LongestStage4.POINTS_UNIT}"),
    )

    private fun openList() {
        open()
        tab("帳戶")
        waitFor("新增帳戶")
        settle()
    }

    /**
     * Turns 顯示已封存 on and waits for the row [name]. The list reads the archived objects off the main thread and draws only the rows that
     * show, so the wait scrolls to the row; the list then goes back to its top, where [check] starts.
     */
    private fun showArchived(name: String) {
        compose.onNode(isToggleable()).performClick()
        val list = compose.onAllNodes(hasScrollToNodeAction()).onLast()
        compose.waitUntilAfterIdle(10_000) { runCatching { list.performScrollToNode(hasText(name)) }.isSuccess }
        settle()
        compose.runOnUiThread { list.fetchSemanticsNode().config[SemanticsActions.ScrollBy].action?.invoke(0f, -1_000_000f) }
        settle()
    }

    @Test
    fun withTwoCardsAndAPointsAccountAtTheLengthsOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedStage4Typical(it, today) }
        openList()

        // A card name and a points name of the design are short: they show whole also with the largest font (the amount goes under the name).
        check("typical", tight = tight + setOf("玉山卡", "富邦卡", "商店會員點數"))
    }

    @Test
    fun theCardRowsStandUnderTheirAccountInsideItsWidthAndThePointsSectionIsUnderTheAccounts() {
        seed { seedStage4Typical(it, today) }
        openList()
        // The rows of the account are below the window with a larger font (the list draws only the rows that show): they come into it first.
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("富邦卡"))
        compose.waitForIdle()

        val page = audit()

        val account = page.text("薪資帳戶").box
        val billed = page.text("玉山卡").box
        val plain = page.text("富邦卡").box
        assertTrue(billed.top >= account.bottom && plain.top >= account.bottom, "the card rows are under the name of their account: $account, $billed, $plain")
        assertTrue(billed.left > account.left, "a card row is indented: $account, $billed")
        // A card with a closing day shows 本期應繳 and 未出帳; a card without one shows neither.
        assertEquals(1, page.textsOf("本期應繳").size)
        assertEquals(1, page.textsOf("未出帳").size)
        assertEquals(2, page.textsOf("未繳金額").size)
    }

    @Test
    fun withTheLongestNamesAndAmountsACardNameAndAPointsNameEndWithAnEllipsisAndEveryAmountShowsWhole() {
        seed { seedStage4Longest(it, today) }
        openList()

        val page = check(
            "longest",
            longestAllowed,
            tight,
        )

        // The amounts of a card row always show whole on one line: a cut amount reads as another amount.
        for (amount in page.texts.filter { it.text.startsWith("NT$") || it.text.startsWith("-NT$") }) {
            assertTrue(!amount.cut && amount.lines == 1, "the amount [${amount.text}] shows whole on one line: $amount")
        }
    }

    @Test
    fun withTheArchivedCardAndTheArchivedPointsAccountTheirTagsAndRowsShowWhole() {
        seed { seedStage4Longest(it, today) }
        openList()
        showArchived(LongestStage4.CARD_ARCHIVED)

        val page = check(
            "longest archived",
            longestAllowed,
            tight,
        )

        assertTrue(page.textsOf("已封存").isNotEmpty() || largestFont, "the tag of an archived object shows. Texts: ${page.texts.map { it.text }}")
    }
}
