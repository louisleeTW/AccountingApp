package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import kotlin.test.Test
import kotlin.test.assertEquals

class RecurringScheduleTest {
    private fun dues(period: RecurringPeriod, anchor: CalendarDate, count: Int) =
        period.dueDates(anchor).take(count).toList()

    @Test
    fun monthlyFromJanuary31GivesTheMonthEndDatesOfTheSpecification() {
        assertEquals(
            listOf(date(2027, 1, 31), date(2027, 2, 28), date(2027, 3, 31), date(2027, 4, 30)),
            dues(RecurringPeriod.MONTHLY, date(2027, 1, 31), 4),
        )
    }

    @Test
    fun monthlyFromJanuary31OfALeapYearGivesFebruary29() {
        assertEquals(
            listOf(date(2028, 1, 31), date(2028, 2, 29)),
            dues(RecurringPeriod.MONTHLY, date(2028, 1, 31), 2),
        )
    }

    @Test
    fun monthlyKeepsTheStartDayAfterAShortMonth() {
        assertEquals(date(2027, 5, 31), dues(RecurringPeriod.MONTHLY, date(2027, 1, 31), 5).last())
    }

    @Test
    fun yearlyFromFebruary29GivesFebruary28InCommonYearsAndFebruary29InLeapYears() {
        assertEquals(
            listOf(date(2028, 2, 29), date(2029, 2, 28), date(2030, 2, 28), date(2031, 2, 28), date(2032, 2, 29)),
            dues(RecurringPeriod.YEARLY, date(2028, 2, 29), 5),
        )
    }

    @Test
    fun yearlyKeepsMonthAndDay() {
        assertEquals(
            listOf(date(2027, 8, 15), date(2028, 8, 15), date(2029, 8, 15)),
            dues(RecurringPeriod.YEARLY, date(2027, 8, 15), 3),
        )
    }

    @Test
    fun dailyGivesEveryDayAcrossMonthAndYearEnds() {
        assertEquals(
            listOf(date(2027, 12, 30), date(2027, 12, 31), date(2028, 1, 1), date(2028, 1, 2)),
            dues(RecurringPeriod.DAILY, date(2027, 12, 30), 4),
        )
    }

    @Test
    fun dailyCrossesFebruary29OfALeapYear() {
        assertEquals(
            listOf(date(2028, 2, 28), date(2028, 2, 29), date(2028, 3, 1)),
            dues(RecurringPeriod.DAILY, date(2028, 2, 28), 3),
        )
    }

    @Test
    fun weeklyGivesTheSameWeekdayEverySevenDays() {
        assertEquals(
            listOf(date(2027, 3, 10), date(2027, 3, 17), date(2027, 3, 24), date(2027, 3, 31), date(2027, 4, 7)),
            dues(RecurringPeriod.WEEKLY, date(2027, 3, 10), 5),
        )
    }

    @Test
    fun firstDueDateIsTheAnchor() {
        for (period in RecurringPeriod.entries) {
            assertEquals(date(2027, 6, 15), dues(period, date(2027, 6, 15), 1).single())
        }
    }

    @Test
    fun epochDayConversionRoundTripsAndKnownWeekdaysMatch() {
        val sunday = date(2027, 1, 31).toEpochDay()
        val wednesday = date(2027, 3, 10).toEpochDay()

        assertEquals(date(2027, 1, 31), calendarDateOfEpochDay(sunday))
        assertEquals(date(2028, 2, 29), calendarDateOfEpochDay(date(2028, 2, 29).toEpochDay()))
        assertEquals(0L, date(1970, 1, 1).toEpochDay())
        assertEquals(1L, date(1970, 1, 2).toEpochDay() - date(1970, 1, 1).toEpochDay())
        assertEquals(3L, (wednesday - sunday) % 7)
    }
}
