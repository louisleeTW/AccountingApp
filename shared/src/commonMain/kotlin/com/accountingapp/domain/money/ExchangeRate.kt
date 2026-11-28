package com.accountingapp.domain.money

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.fail

/**
 * An exchange rate: 1 unit of a foreign currency = the rate in TWD, more than 0, at most 6 decimals, at most 9,999.999999.
 * It holds the value as a whole number of millionths, so it is exact.
 */
class ExchangeRate private constructor(val micros: Long) {
    override fun equals(other: Any?): Boolean = other is ExchangeRate && other.micros == micros
    override fun hashCode(): Int = micros.hashCode()

    /** At least two decimals and no other trailing zero: 31.00, 31.50, 0.215, 32.311558. */
    override fun toString(): String {
        val whole = micros / MICROS_PER_UNIT
        val fraction = (micros % MICROS_PER_UNIT).toString().padStart(DECIMALS, '0').trimEnd('0').padEnd(2, '0')
        return "$whole.$fraction"
    }

    /** This rate, or [DomainError.ExchangeRateTooLarge] when it is above [MAX_MICROS]. */
    fun requireWithinLimit(): ExchangeRate {
        if (micros > MAX_MICROS) fail(DomainError.ExchangeRateTooLarge)
        return this
    }

    companion object {
        const val DECIMALS = 6
        private const val MICROS_PER_UNIT = 1_000_000L

        /** The upper limit of a rate that a user can save, 9,999.999999, in millionths. */
        const val MAX_MICROS = 9_999_999_999L
        private const val MAX_WHOLE = MAX_MICROS / MICROS_PER_UNIT
        private val pattern = Regex("""^(\d*)(?:\.(\d*))?$""")

        /**
         * Commas and surrounding spaces are ignored. Text that is no positive number fails with [DomainError.InitialRateNotPositive],
         * text with more than 6 decimals with [DomainError.InitialRateTooManyDecimals], and a value above [MAX_MICROS] with
         * [DomainError.ExchangeRateTooLarge].
         */
        fun parse(text: String): ExchangeRate {
            val match = pattern.matchEntire(text.trim().replace(",", "")) ?: fail(DomainError.InitialRateNotPositive)
            val (wholeText, fractionText) = match.destructured
            if (wholeText.isEmpty() && fractionText.isEmpty()) fail(DomainError.InitialRateNotPositive)
            if (fractionText.length > DECIMALS) fail(DomainError.InitialRateTooManyDecimals)
            // A whole part of digits only that does not fit in a Long is above the limit too.
            val whole = if (wholeText.isEmpty()) 0L else wholeText.toLongOrNull() ?: fail(DomainError.ExchangeRateTooLarge)
            if (whole > MAX_WHOLE) fail(DomainError.ExchangeRateTooLarge)
            val micros = whole * MICROS_PER_UNIT + fractionText.padEnd(DECIMALS, '0').toLong()
            if (micros <= 0) fail(DomainError.InitialRateNotPositive)
            return ExchangeRate(micros)
        }

        /**
         * A stored or fetched value: it is read as it is, with no upper limit. It fails with [DomainError.InitialRateNotPositive]
         * when [micros] is 0 or less. A service refuses a value above [MAX_MICROS] with [requireWithinLimit].
         */
        fun ofMicros(micros: Long): ExchangeRate {
            if (micros <= 0) fail(DomainError.InitialRateNotPositive)
            return ExchangeRate(micros)
        }
    }
}
