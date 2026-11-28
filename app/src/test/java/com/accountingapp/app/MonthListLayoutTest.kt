package com.accountingapp.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * The 月份清單 page as a phone draws it (frames 102:2, 102:186 of `MonthlyScreen`): the month switcher, the tables 支出 and 收入, and the record cards.
 */
class MonthListLayoutTest(phone: Phone) : LayoutScreenTest(phone) {
    private val month = "%d/%02d".format(today.year, today.month)
    private val tight = setOf("月份清單", month, "上個月", "下個月") + BOTTOM_BAR

    private fun openMonth() {
        open()
        tab("月份")
        waitFor("月份清單")
        settle()
    }

    @Test
    fun withTheDataOfTheDesignNoTextWrapsOrIsCutAndNoPartsOverlap() {
        seed { seedTypical(it, today) }
        openMonth()

        // The title of a transfer (the two accounts) and the line of the store and the note wrap by whole lines when they do not fit
        // (`MonthTextRole.CardTitle`, `MonthTextRole.Summary`).
        val page = check("typical", Allowed(wraps = setOf("薪資帳戶 → 美元帳戶", "薪資帳戶 → 現金", "商店 *")), tight)

        assertOneRow("month switcher", page.control("上個月").rect, page.text(month).laidOut, page.control("下個月").rect)
        if (!largestFont) {
            // A row of a table: the amount is on the row of its category, to the right of it.
            val food = page.textsOf("餐飲").first()
            val amount = page.texts.first { it.ink.top < food.ink.bottom && it.ink.bottom > food.ink.top && it.ink.left > food.ink.left }
            assertOneRow("table row", food.ink, amount.ink)
        }
        if (designFont) {
            // Frames 102:186 and 102:2: the card of a transfer between two currencies is 111 high.
            assertEquals(111f, page.controls.first { it.label.startsWith("薪資帳戶 → 美元帳戶") }.rect.height)
        }
    }

    @Test
    fun theArrowsOfTheMonthSwitcherTakeTapsInAnAreaOf48By48() {
        seed { seedTypical(it, today) }
        openMonth()

        val page = audit()

        // The arrows are drawn 24 x 40 (the size of the frame); the area that takes the tap must still be 48 x 48.
        for (label in listOf("上個月", "下個月")) {
            val arrow = page.control(label)
            assertTrue(arrow.touch.width >= 48f && arrow.touch.height >= 48f, "$label takes taps in ${arrow.touch.width} x ${arrow.touch.height}")
        }
    }

    @Test
    fun withTheLongestNamesAndAmountsEveryNameAndAmountShowsWholeOrEndsWithAnEllipsis() {
        seed { seedLongest(it, today) }
        openMonth()

        // The title and the summary lines of a record card wrap by whole lines (`MonthTextRole.CardTitle`, `MonthTextRole.Summary`).
        // The name of a category in a table takes one line and ends with an ellipsis; an amount always shows whole.
        val page = check(
            "longest",
            Allowed(
                wraps = setOf("${Longest.ACCOUNT_A} → *", Longest.EXPENSE, Longest.EXPENSE_2, Longest.INCOME, "商店 *", Longest.ACCOUNT_A, Longest.ACCOUNT_B, Longest.ACCOUNT_USD),
                ellipsis = setOf(Longest.EXPENSE, Longest.EXPENSE_2, Longest.INCOME),
            ),
            tight,
        )

        val name = page.texts.first { it.text == Longest.EXPENSE && it.ellipsis }
        assertEquals(1, name.lines, "the longest category name of a table takes one line")
        val amount = page.texts.first { it.ink.top < name.ink.bottom && it.ink.bottom > name.ink.top && it.ink.left >= name.ink.right }
        assertTrue(!amount.cut, "the amount [${amount.text}] of the row shows whole")
    }

    @Test
    fun aMonthWithoutARecordShowsItsTextWhole() {
        open()
        tab("月份")
        waitFor("月份清單")
        settle()

        check("empty", tight = tight)
    }
}
