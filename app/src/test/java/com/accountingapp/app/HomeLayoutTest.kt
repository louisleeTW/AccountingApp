package com.accountingapp.app

import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollToNode
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.CardDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 首頁 page as a phone draws it (frames 97:2, 97:80, 97:97 of `HomeScreen`): the title row with the buttons 週期紀錄 and 商店, the
 * total card, the button 新增紀錄, the account cards and the bottom bar.
 */
class HomeLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    /** The fixed labels of the page: with the largest font they still take one line, whole, inside the window. */
    private val tight = setOf("首頁", "週期紀錄", "商店", "新增紀錄") + BOTTOM_BAR

    /** The fixed labels that the stage-4 page adds: the hint, the figures of the total card, the label 帳戶 and the title 點數. */
    private val tightStage4 = tight + setOf("上個月尚未對帳", "總資產", "信用卡未繳", "淨資產", "帳戶", "點數")

    /** A points account name of the longest length that the app accepts (20 characters). */
    private val longPointsName = "全國加油站與便利商店聯名會員紅利點數專用"

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedTypical(it, today) }
        open()

        val page = check("typical", tight = tight)

        // One row; with the largest font the two buttons are on a second line under the title.
        if (!largestFont) assertOneRow("title row", page.textsOf("首頁").first().laidOut, page.control("週期紀錄").rect, page.control("商店").rect)
        assertOneRow("buttons of the title row", page.control("週期紀錄").rect, page.control("商店").rect)
        if (designFont) {
            // The sizes that `HomeScreen` draws at font scale 1.0: the button 新增紀錄 is as wide as the content (16 from each edge) and 40 high.
            assertEquals(phone.widthDp - 32f, page.control("新增紀錄").rect.width)
            assertEquals(40f, page.control("新增紀錄").rect.height)
            // The account cards are 70 high and 8 apart.
            assertEquals(78f, page.text("美元帳戶").laidOut.top - page.text("現金").laidOut.top)
        }
    }

    @Test
    fun withTheLongestNamesAndAmountsANameEndsWithAnEllipsisAndEveryAmountShowsWhole() {
        seed { seedLongest(it, today) }
        open()

        // An account name takes one line and ends with an ellipsis (`AccountNameRow`); the total may take a second line.
        val page = check("longest", Allowed(ellipsis = Longest.ACCOUNT_NAMES, wraps = setOf("NT$ *", "-NT$ *")), tight)

        // The balance of a card stays whole, on one line, to the right of the name.
        if (!largestFont) {
            val name = page.texts.first { it.text in Longest.ACCOUNT_NAMES }
            val balance = page.texts.first { it.laidOut.left > name.laidOut.right && it.laidOut.top < name.laidOut.bottom && it.laidOut.bottom > name.laidOut.top }
            assertEquals(1, balance.lines)
            assertOneRow("name and balance", name.laidOut, balance.laidOut)
        }
    }

    @Test
    fun withoutAnAccountTheEmptyCardShowsItsTextWhole() {
        open()

        check("empty", Allowed(wraps = setOf("尚無帳戶*")), tight)
    }

    @Test
    fun withACreditCardAPointsAccountAndTheHintNoTextWrapsOrIsCutAndTheCardLineStandsUnderTheType() {
        seed { s ->
            val salary = seedTypical(s, today).salary
            s.cards.create(CardDraft("玉山卡", salary, initialUnpaid = 12_800))
            s.accounts.create("商店會員點數", AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 1_234)
        }
        open()

        val page = check("typicalWithCardPointsAndHint", tight = tightStage4)

        assertTrue(page.texts.any { it.text == "上個月尚未對帳" }, "the hint shows. Texts: ${page.texts.map { it.text }}")
        // The row of the account is below the window with a larger font (the page scrolls): it comes into the window first.
        compose.onAllNodes(hasScrollToNodeAction()).onLast().performScrollToNode(hasText("信用卡未繳 NT$ 12,800"))
        compose.waitForIdle()
        val shown = audit()
        val name = shown.text("薪資帳戶").laidOut
        // The type of the same row: the text 活存 nearest under the name, from the same left edge (the row 美元帳戶 above has a type 活存 too).
        val type = shown.textsOf("活存").filter { it.laidOut.left == name.left && it.laidOut.top >= name.bottom }.minBy { it.laidOut.top }.laidOut
        val cardLine = shown.text("信用卡未繳 NT$ 12,800")
        val balance = shown.text("NT$ 1,389,250").laidOut
        // Name, type and card line stand in this order, from the same left edge, with nothing between them; the line takes one line.
        assertEquals(name.left, cardLine.laidOut.left)
        assertTrue(type.top - name.bottom <= 4f, "the type is directly under the name: $name, $type")
        assertTrue(cardLine.laidOut.top >= type.bottom && cardLine.laidOut.top - type.bottom <= 4f, "the card line is directly under the type: $type, ${cardLine.laidOut}")
        assertEquals(1, cardLine.lines)
        // Frame 244:32: where the line stands beside the balance, the balance is centred on the three lines.
        if (cardLine.laidOut.right <= balance.left - 12f) {
            assertEquals((name.top + cardLine.laidOut.bottom) / 2, (balance.top + balance.bottom) / 2, 1f, "the balance is centred on the three lines: $name, ${cardLine.laidOut}, $balance")
        }
    }

    @Test
    fun withTheLongestNamesAndAmountsAndTwoCardsAPointsAccountAndTheHintEveryAmountAndTheCardLineShowWhole() {
        seed { s ->
            val ids = seedLongest(s, today)
            s.cards.create(CardDraft("甲卡", ids.a, initialUnpaid = Longest.MAX_TWD))
            s.cards.create(CardDraft("乙卡", ids.a, initialUnpaid = Longest.MAX_TWD))
            s.accounts.create(longPointsName, AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 999_999_999)
        }
        open()

        // A name takes one line and ends with an ellipsis; the amounts of the total card may take a second line (as in the case of the longest data).
        val page = check("longestWithCardsPointsAndHint", Allowed(ellipsis = Longest.ACCOUNT_NAMES + longPointsName, wraps = setOf("NT$ *", "-NT$ *")), tightStage4)

        assertTrue(page.texts.any { it.text == "上個月尚未對帳" }, "the hint shows. Texts: ${page.texts.map { it.text }}")
        // The line 信用卡未繳 of the account with the two cards is not allowed to wrap: `check` reads it at every scroll position of the page.
    }
}
