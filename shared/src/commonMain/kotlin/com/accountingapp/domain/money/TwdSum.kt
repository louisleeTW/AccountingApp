package com.accountingapp.domain.money

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.fail

/** The sum of TWD values of the reports (month list, budget page). */
internal object TwdSum {
    /**
     * Adds [values] one by one. A partial or final sum that does not fit in a 64-bit integer fails with
     * [DomainError.TwdValueOutOfRange], so a report never shows a wrapped number.
     */
    fun of(values: Iterable<Long>): Long {
        var sum = 0L
        for (value in values) {
            val next = sum + value
            if (((sum xor next) and (value xor next)) < 0) fail(DomainError.TwdValueOutOfRange)
            sum = next
        }
        return sum
    }
}
