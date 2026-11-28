package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The 首頁 page as a phone draws it (frames 97:2, 97:80, 97:97 of `HomeScreen`): the title row with the buttons 週期紀錄 and 商店, the
 * total card, the button 新增紀錄, the account cards and the bottom bar.
 */
class HomeLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    /** The fixed labels of the page: with the largest font they still take one line, whole, inside the window. */
    private val tight = setOf("首頁", "週期紀錄", "商店", "新增紀錄") + BOTTOM_BAR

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
}
