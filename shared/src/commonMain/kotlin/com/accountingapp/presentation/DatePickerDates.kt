package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate

private const val MILLIS_PER_DAY = 86_400_000L

/**
 * The Material 3 date picker gives the selected day as UTC midnight in epoch milliseconds.
 * This gives the calendar date of that day, without the device time zone.
 */
fun calendarDateFromPickerMillis(millis: Long): CalendarDate {
    // Days to civil date (Howard Hinnant's algorithm), with the era starting 0000-03-01.
    val z = millis.floorDiv(MILLIS_PER_DAY) + 719_468
    val era = z.floorDiv(146_097L)
    val dayOfEra = z - era * 146_097
    val yearOfEra = (dayOfEra - dayOfEra / 1_460 + dayOfEra / 36_524 - dayOfEra / 146_096) / 365
    val dayOfYear = dayOfEra - (365 * yearOfEra + yearOfEra / 4 - yearOfEra / 100)
    val monthIndex = (5 * dayOfYear + 2) / 153
    val day = (dayOfYear - (153 * monthIndex + 2) / 5 + 1).toInt()
    val month = (if (monthIndex < 10) monthIndex + 3 else monthIndex - 9).toInt()
    val year = (yearOfEra + era * 400 + if (month <= 2) 1 else 0).toInt()
    return CalendarDate(year, month, day)
}

/** UTC midnight of this date in epoch milliseconds, the value that the Material 3 date picker takes. */
fun CalendarDate.toPickerMillis(): Long {
    val y = (if (month <= 2) year - 1 else year).toLong()
    val era = y.floorDiv(400L)
    val yearOfEra = y - era * 400
    val monthIndex = if (month > 2) month - 3 else month + 9
    val dayOfYear = (153 * monthIndex + 2) / 5 + day - 1
    val dayOfEra = yearOfEra * 365 + yearOfEra / 4 - yearOfEra / 100 + dayOfYear
    return (era * 146_097 + dayOfEra - 719_468) * MILLIS_PER_DAY
}

/** The date as the specification shows it: yyyy/MM/dd. */
fun formatDate(date: CalendarDate): String =
    "${date.year.toString().padStart(4, '0')}/${date.month.toString().padStart(2, '0')}/${date.day.toString().padStart(2, '0')}"
