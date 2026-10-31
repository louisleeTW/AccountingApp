package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import kotlin.test.Test
import kotlin.test.assertEquals

/** The Material 3 date picker gives and takes the selected day as UTC midnight in epoch milliseconds. */
class DatePickerDatesTest {
    private val dayMillis = 86_400_000L

    @Test
    fun pickerMillisAreConvertedToTheCalendarDate() {
        assertEquals(CalendarDate(1970, 1, 1), calendarDateFromPickerMillis(0))
        assertEquals(CalendarDate(2027, 3, 31), calendarDateFromPickerMillis(1_806_451_200_000))
        assertEquals(CalendarDate(2024, 2, 29), calendarDateFromPickerMillis(1_709_164_800_000))
        assertEquals(CalendarDate(1969, 12, 31), calendarDateFromPickerMillis(-dayMillis))
    }

    @Test
    fun timeInsideTheDayGivesTheSameDate() {
        assertEquals(CalendarDate(2027, 3, 31), calendarDateFromPickerMillis(1_806_451_200_000 + dayMillis - 1))
    }

    @Test
    fun calendarDateIsConvertedToPickerMillisAndBack() {
        val dates = listOf(CalendarDate(2027, 3, 31), CalendarDate(2000, 2, 29), CalendarDate(1900, 3, 1), CalendarDate(2100, 12, 31))

        dates.forEach { assertEquals(it, calendarDateFromPickerMillis(it.toPickerMillis())) }
        assertEquals(1_806_451_200_000, CalendarDate(2027, 3, 31).toPickerMillis())
    }

    @Test
    fun dateIsShownAsYearMonthDayWithSlashes() {
        assertEquals("2027/03/31", formatDate(CalendarDate(2027, 3, 31)))
        assertEquals("2026/11/05", formatDate(CalendarDate(2026, 11, 5)))
    }
}
