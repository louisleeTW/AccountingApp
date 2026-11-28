package com.accountingapp.domain.money

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.fail

/** The sum of TWD values of the reports (month list, budget page, asset overview). */
internal object TwdSum {
    /**
     * Adds [values] one by one. A partial or final sum that does not fit in a 64-bit integer fails with
     * [DomainError.TwdValueOutOfRange], so a report never shows a wrapped number.
     */
    fun of(values: Iterable<Long>): Long {
        var sum = 0L
        for (value in values) sum = add(sum, value)
        return sum
    }

    /** [a] plus [b]. A result that does not fit in a 64-bit integer fails with [DomainError.TwdValueOutOfRange]. */
    fun add(a: Long, b: Long): Long {
        val sum = a + b
        if (((a xor sum) and (b xor sum)) < 0) fail(DomainError.TwdValueOutOfRange)
        return sum
    }
}
