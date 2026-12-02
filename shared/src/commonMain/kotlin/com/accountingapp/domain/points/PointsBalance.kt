package com.accountingapp.domain.points

/** The balance of a points account and the save rule that guards it. */
object PointsBalance {
    /** Initial points + increases - decreases, over all the given records (also dated after today). No upper limit. */
    fun of(initialPoints: Long?, records: List<PointsRecord>): Long = (initialPoints ?: 0L) + records.sumOf { it.signedPoints }

    /**
     * A save is refused when it makes the balance lower than [before] and the result [after] is lower than 0. A save
     * that keeps or raises the balance is allowed even when the result is below 0.
     */
    fun refuses(before: Long, after: Long): Boolean = after < before && after < 0
}

/** The text of points: `1,234 點`, `-5 點`; a record row `+1,234 點` or `-34 點`. */
object PointsFormat {
    fun balance(points: Long, unit: String): String = "${grouped(points)} $unit"

    fun signed(type: PointsRecordType, points: Long, unit: String): String =
        (if (type == PointsRecordType.INCREASE) "+" else "-") + "${grouped(points)} $unit"

    private fun grouped(value: Long): String {
        val digits = value.toString().removePrefix("-")
        val text = digits.reversed().chunked(3).joinToString(",").reversed()
        return if (value < 0) "-$text" else text
    }
}
