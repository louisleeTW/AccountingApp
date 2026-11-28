package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth

/** The dates of a card that follow from its closing day and its due day (信用卡.md 結帳日與繳款截止日). */
object CardStatementDates {
    /** The [day] (1 to 31) of [month]; the last day of the month when the month is shorter, so day 31 of 2027/02 is 2027/02/28. */
    fun dayOf(month: YearMonth, day: Int): CalendarDate =
        CalendarDate(month.year, month.month, minOf(day, month.lengthInDays()))

    /** The latest statement date that is not after [today]: [today] itself when it is a closing day. */
    fun latestStatementDate(closingDay: Int, today: CalendarDate): CalendarDate {
        val thisMonth = dayOf(today.yearMonth, closingDay)
        return if (thisMonth <= today) thisMonth else dayOf(today.yearMonth.previous(), closingDay)
    }

    /** The next due date that is not before [today]: [today] itself when it is a due day. */
    fun nextDueDate(dueDay: Int, today: CalendarDate): CalendarDate {
        val thisMonth = dayOf(today.yearMonth, dueDay)
        return if (thisMonth >= today) thisMonth else dayOf(today.yearMonth.next(), dueDay)
    }
}
