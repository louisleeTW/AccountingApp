package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth

/** [EVERY_N_DAYS] is the cycle 每 N 天: its N is [RecurringRule.intervalDays], an integer from 2 to 365. */
enum class RecurringPeriod { DAILY, WEEKLY, MONTHLY, YEARLY, EVERY_N_DAYS }

/**
 * The due dates of a period that follow [anchor]: the first one is [anchor] itself. The interval is always 1, except for
 * [RecurringPeriod.EVERY_N_DAYS], where it is [intervalDays] (the other periods ignore it).
 * - Daily: every day. Weekly: the weekday of [anchor]. Every N days: each due date is N days after the one before.
 * - Monthly: the day of [anchor]; a month without that day gives its last day.
 * - Yearly: the month and day of [anchor]; 29 February in a year that is not a leap year gives 28 February.
 */
fun RecurringPeriod.dueDates(anchor: CalendarDate, intervalDays: Int = 1): Sequence<CalendarDate> = when (this) {
    RecurringPeriod.DAILY -> generateSequence(0L) { it + 1 }.map { calendarDateOfEpochDay(anchor.toEpochDay() + it) }
    RecurringPeriod.WEEKLY -> generateSequence(0L) { it + 1 }.map { calendarDateOfEpochDay(anchor.toEpochDay() + 7 * it) }
    RecurringPeriod.EVERY_N_DAYS ->
        generateSequence(0L) { it + 1 }.map { calendarDateOfEpochDay(anchor.toEpochDay() + intervalDays.toLong() * it) }
    RecurringPeriod.MONTHLY -> generateSequence(0) { it + 1 }.map { monthsLater ->
        val month = YearMonth(anchor.year, anchor.month).plusMonths(monthsLater)
        CalendarDate(month.year, month.month, minOf(anchor.day, month.lengthInDays()))
    }
    RecurringPeriod.YEARLY -> generateSequence(0) { it + 1 }.map { yearsLater ->
        val year = anchor.year + yearsLater
        CalendarDate(year, anchor.month, minOf(anchor.day, YearMonth(year, anchor.month).lengthInDays()))
    }
}

private fun YearMonth.plusMonths(count: Int): YearMonth {
    val index = year * 12 + (month - 1) + count
    return YearMonth(index / 12, index % 12 + 1)
}

/** Days since 1970/01/01 in the proleptic Gregorian calendar. */
internal fun CalendarDate.toEpochDay(): Long {
    val y = if (month <= 2) year - 1L else year.toLong()
    val era = y.floorDiv(400L)
    val yearOfEra = y - era * 400
    val shiftedMonth = (month + 9) % 12
    val dayOfYear = (153 * shiftedMonth + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    return era * 146_097 + dayOfEra - 719_468
}

internal fun calendarDateOfEpochDay(epochDay: Long): CalendarDate {
    val shifted = epochDay + 719_468
    val era = shifted.floorDiv(146_097L)
    val dayOfEra = shifted - era * 146_097
    val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val shiftedMonth = (5 * dayOfYear + 2) / 153
    val day = (dayOfYear - (153 * shiftedMonth + 2) / 5 + 1).toInt()
    val month = (if (shiftedMonth < 10) shiftedMonth + 3 else shiftedMonth - 9).toInt()
    val year = (yearOfEra + era * 400 + if (month <= 2) 1 else 0).toInt()
    return CalendarDate(year, month, day)
}
