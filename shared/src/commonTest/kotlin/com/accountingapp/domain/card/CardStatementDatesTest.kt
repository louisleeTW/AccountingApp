package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals

/** 信用卡.md 結帳日與繳款截止日: the day of a month, the latest statement date, and the next due date. */
class CardStatementDatesTest {
    private fun date(year: Int, month: Int, day: Int) = CalendarDate(year, month, day)

    // ---- the date of a day in a month ----

    @Test
    fun theDay31OfNovember2026IsNovember30() {
        assertEquals(date(2026, 11, 30), CardStatementDates.dayOf(YearMonth(2026, 11), 31))
    }

    @Test
    fun theDay31OfFebruary2027IsFebruary28() {
        assertEquals(date(2027, 2, 28), CardStatementDates.dayOf(YearMonth(2027, 2), 31))
    }

    @Test
    fun theDay31OfFebruaryOfALeapYearIsFebruary29() {
        assertEquals(date(2028, 2, 29), CardStatementDates.dayOf(YearMonth(2028, 2), 31))
    }

    @Test
    fun aDayThatTheMonthHasIsThatDay() {
        assertEquals(date(2026, 11, 5), CardStatementDates.dayOf(YearMonth(2026, 11), 5))
        assertEquals(date(2026, 12, 31), CardStatementDates.dayOf(YearMonth(2026, 12), 31))
        assertEquals(date(2026, 11, 30), CardStatementDates.dayOf(YearMonth(2026, 11), 30))
    }

    // ---- the latest statement date: not after today ----

    @Test
    fun withTheClosingDay5AndTodayNovember25TheLatestStatementDateIsNovember5() {
        assertEquals(date(2026, 11, 5), CardStatementDates.latestStatementDate(5, date(2026, 11, 25)))
    }

    @Test
    fun withTheClosingDay31AndTodayNovember25TheLatestStatementDateIsOctober31() {
        assertEquals(date(2026, 10, 31), CardStatementDates.latestStatementDate(31, date(2026, 11, 25)))
    }

    @Test
    fun onTheClosingDayItselfTheLatestStatementDateIsToday() {
        assertEquals(date(2026, 11, 25), CardStatementDates.latestStatementDate(25, date(2026, 11, 25)))
    }

    @Test
    fun theDayAfterTheClosingDayTheLatestStatementDateIsStillThatDay() {
        assertEquals(date(2026, 11, 25), CardStatementDates.latestStatementDate(25, date(2026, 11, 26)))
    }

    @Test
    fun theDayBeforeTheClosingDayTheLatestStatementDateIsOfTheMonthBefore() {
        assertEquals(date(2026, 10, 26), CardStatementDates.latestStatementDate(26, date(2026, 11, 25)))
    }

    @Test
    fun inAMonthWithoutTheClosingDayTheLastDayOfTheMonthIsTheStatementDateAndOnThatDayItIsToday() {
        assertEquals(date(2026, 11, 30), CardStatementDates.latestStatementDate(31, date(2026, 11, 30)))
        assertEquals(date(2027, 2, 28), CardStatementDates.latestStatementDate(31, date(2027, 2, 28)))
        assertEquals(date(2027, 2, 28), CardStatementDates.latestStatementDate(30, date(2027, 3, 29)))
    }

    @Test
    fun inJanuaryTheLatestStatementDateOfALaterClosingDayIsInDecemberOfTheYearBefore() {
        assertEquals(date(2026, 12, 31), CardStatementDates.latestStatementDate(31, date(2027, 1, 10)))
    }

    // ---- the next due date: not before today ----

    @Test
    fun withTheDueDay20AndTodayNovember25TheNextDueDateIsDecember20() {
        assertEquals(date(2026, 12, 20), CardStatementDates.nextDueDate(20, date(2026, 11, 25)))
    }

    @Test
    fun onTheDueDayItselfTheNextDueDateIsToday() {
        assertEquals(date(2026, 11, 25), CardStatementDates.nextDueDate(25, date(2026, 11, 25)))
    }

    @Test
    fun beforeTheDueDayTheNextDueDateIsInThisMonth() {
        assertEquals(date(2026, 11, 28), CardStatementDates.nextDueDate(28, date(2026, 11, 25)))
    }

    @Test
    fun theDueDay31InAMonthOf30DaysIsTheLastDayOfThatMonth() {
        assertEquals(date(2026, 11, 30), CardStatementDates.nextDueDate(31, date(2026, 11, 25)))
        assertEquals(date(2026, 11, 30), CardStatementDates.nextDueDate(31, date(2026, 11, 30)))
        assertEquals(date(2027, 2, 28), CardStatementDates.nextDueDate(31, date(2027, 2, 1)))
    }

    @Test
    fun inDecemberTheNextDueDateOfAnEarlierDueDayIsInJanuaryOfTheNextYear() {
        assertEquals(date(2027, 1, 20), CardStatementDates.nextDueDate(20, date(2026, 12, 25)))
    }

    @Test
    fun theNextDueDateAfterTheLastDayOfAShortMonthUsesTheShortLengthOfTheNextMonth() {
        assertEquals(date(2027, 2, 28), CardStatementDates.nextDueDate(30, date(2027, 1, 31)))
    }
}
