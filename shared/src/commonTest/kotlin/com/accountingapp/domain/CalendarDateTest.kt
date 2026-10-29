package com.accountingapp.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CalendarDateTest {
    @Test
    fun datesCompareByYearThenMonthThenDay() {
        val dates = listOf(
            CalendarDate(2026, 11, 1),
            CalendarDate(2025, 12, 31),
            CalendarDate(2026, 10, 31),
        )

        val sorted = dates.sorted()

        assertEquals(
            listOf(CalendarDate(2025, 12, 31), CalendarDate(2026, 10, 31), CalendarDate(2026, 11, 1)),
            sorted,
        )
    }

    @Test
    fun invalidDayIsRejected() {
        assertFailsWith<IllegalArgumentException> { CalendarDate(2026, 2, 29) }
        assertFailsWith<IllegalArgumentException> { CalendarDate(2026, 13, 1) }
    }

    @Test
    fun leapDayIsAccepted() {
        val date = CalendarDate(2028, 2, 29)

        assertEquals(29, date.day)
    }

    @Test
    fun yearMonthContainsFirstAndLastDayOnly() {
        val october = YearMonth(2026, 10)

        assertTrue(CalendarDate(2026, 10, 1) in october)
        assertTrue(CalendarDate(2026, 10, 31) in october)
        assertFalse(CalendarDate(2026, 11, 1) in october)
        assertFalse(CalendarDate(2026, 9, 30) in october)
    }

    @Test
    fun yearMonthMovesAcrossYearBoundary() {
        assertEquals(YearMonth(2027, 1), YearMonth(2026, 12).next())
        assertEquals(YearMonth(2025, 12), YearMonth(2026, 1).previous())
    }
}
