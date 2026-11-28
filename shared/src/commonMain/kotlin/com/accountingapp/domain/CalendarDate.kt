package com.accountingapp.domain

/** A calendar date without time zone, in the device local calendar. */
data class CalendarDate(val year: Int, val month: Int, val day: Int) : Comparable<CalendarDate> {
    init {
        require(month in 1..12) { "Month must be 1 to 12: $month" }
        require(day in 1..YearMonth(year, month).lengthInDays()) { "Day is not valid: $year/$month/$day" }
    }

    val yearMonth: YearMonth get() = YearMonth(year, month)

    override fun compareTo(other: CalendarDate): Int =
        compareValuesBy(this, other, { it.year }, { it.month }, { it.day })
}

/** `yyyy-MM-dd`, for example `2026-10-30`: the year padded to 4 digits, the month and the day to 2.
 * Text order equals date order for years 1000 to 9999. */
internal fun CalendarDate.isoText(): String =
    "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}-${day.toString().padStart(2, '0')}"

/** One calendar month, for example 2026/10. */
data class YearMonth(val year: Int, val month: Int) : Comparable<YearMonth> {
    init {
        require(month in 1..12) { "Month must be 1 to 12: $month" }
    }

    operator fun contains(date: CalendarDate): Boolean = date.year == year && date.month == month

    fun next(): YearMonth = if (month == 12) YearMonth(year + 1, 1) else YearMonth(year, month + 1)

    fun previous(): YearMonth = if (month == 1) YearMonth(year - 1, 12) else YearMonth(year, month - 1)

    fun lengthInDays(): Int = when (month) {
        2 -> if (isLeapYear(year)) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    override fun compareTo(other: YearMonth): Int = compareValuesBy(this, other, { it.year }, { it.month })

    private fun isLeapYear(y: Int): Boolean = (y % 4 == 0 && y % 100 != 0) || y % 400 == 0
}
