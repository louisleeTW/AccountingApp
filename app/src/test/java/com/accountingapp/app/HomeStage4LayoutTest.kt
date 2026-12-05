package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * The 首頁 page with the largest stage-4 values as a phone draws it (`HomeScreen`, frames 244:2 and the others): the button 對帳 of the title
 * row, the line 信用卡未繳 of an account with two cards at the largest unpaid amounts, and a points account with the longest name, the
 * largest balance and the longest unit. `HomeLayoutTest` checks the page with a unit of one character.
 */
class HomeStage4LayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val tight = setOf("首頁", "週期紀錄", "商店", "對帳", "新增紀錄", "上個月尚未對帳", "總資產", "信用卡未繳", "淨資產", "帳戶", "點數") + BOTTOM_BAR

    @Test
    fun theButtonReconcileShowsWholeInsideTheWindowAndTakesTaps() {
        seed { seedStage4Typical(it, today) }
        open()

        val page = check("typical", tight = tight)

        val button = page.control("對帳")
        assertTrue(button.rect.left >= 0f && button.rect.right <= phone.widthDp, "the button 對帳 is inside the window: ${button.rect}")
        assertTrue(!page.text("對帳").cut && page.text("對帳").lines == 1, "the label 對帳 shows whole on one line")
        assertTrue(button.touch.width >= 48f && button.touch.height >= 48f, "the button 對帳 takes taps in ${button.touch.width} x ${button.touch.height}")
    }

    @Test
    fun withTheLargestCardAmountsAndTheLongestPointsUnitEveryAmountShowsWhole() {
        seed { seedStage4Longest(it, today) }
        open()

        val page = check(
            "longest",
            // A name takes one line and ends with an ellipsis. An amount of the total card may take a second line after the currency sign,
            // and so may the balance of a points account with nine digits and a unit of five characters (the unit goes under the number).
            Allowed(
                ellipsis = Longest.ACCOUNT_NAMES + LongestStage4.POINTS_NAMES,
                wraps = setOf("NT$ *", "-NT$ *", "* ${LongestStage4.POINTS_UNIT}"),
            ),
            tight,
        )

        for (amount in page.texts.filter { it.text.contains("NT$") || it.text.endsWith(LongestStage4.POINTS_UNIT) }) {
            assertTrue(!amount.cut, "the amount [${amount.text}] shows whole: $amount")
        }
    }
}
