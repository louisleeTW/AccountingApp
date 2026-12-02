package com.accountingapp.domain.points

import kotlin.test.Test
import kotlin.test.assertEquals

/** The text of a points balance: `#,##0 *`, `*` the unit with one space (account list and points account page). */
class PointsFormatTest {
    @Test
    fun aBalanceIsGroupedByThousandsAndFollowedByASpaceAndTheUnit() {
        assertEquals("1,234 點", PointsFormat.balance(1_234, "點"))
        assertEquals("1,200 點", PointsFormat.balance(1_200, "點"))
        assertEquals("12,345,678 哩", PointsFormat.balance(12_345_678, "哩"))
        assertEquals("999,999,999 點", PointsFormat.balance(999_999_999, "點"))
        assertEquals("3,999,999,996 點", PointsFormat.balance(3_999_999_996, "點"))
    }

    @Test
    fun aSmallBalanceHasNoSeparator() {
        assertEquals("0 點", PointsFormat.balance(0, "點"))
        assertEquals("5 點", PointsFormat.balance(5, "點"))
        assertEquals("999 點", PointsFormat.balance(999, "點"))
    }

    @Test
    fun aNegativeBalanceHasTheMinusSignBeforeTheNumber() {
        assertEquals("-5 點", PointsFormat.balance(-5, "點"))
        assertEquals("-1,234 哩", PointsFormat.balance(-1_234, "哩"))
        assertEquals("-1,000,000 點", PointsFormat.balance(-1_000_000, "點"))
    }

    @Test
    fun aRecordRowShowsAPlusOrAMinusSignAndTheUnit() {
        assertEquals("+1,234 點", PointsFormat.signed(PointsRecordType.INCREASE, 1_234, "點"))
        assertEquals("-34 點", PointsFormat.signed(PointsRecordType.DECREASE, 34, "點"))
        assertEquals("+999,999,999 哩", PointsFormat.signed(PointsRecordType.INCREASE, 999_999_999, "哩"))
    }
}
