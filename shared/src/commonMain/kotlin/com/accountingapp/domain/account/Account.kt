package com.accountingapp.domain.account

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.fail

enum class AccountType { CURRENT, FIXED_DEPOSIT, CASH }

enum class Currency { TWD }

data class Account(
    val id: String,
    val name: String,
    val type: AccountType,
    /** Whole New Taiwan dollars. Can be negative. */
    val initialBalance: Long,
    val maturityDate: CalendarDate? = null,
    val interestRate: InterestRate? = null,
    val archived: Boolean = false,
    val currency: Currency = Currency.TWD,
    /** Whole New Taiwan dollars, 0 to 999,999,999. Null means no minimum balance. Only a warning; it blocks nothing. */
    val minimumBalance: Long? = null,
)

/** Annual interest rate in percent, 0 to 100, at most two decimals. A note only; no interest is calculated. */
class InterestRate private constructor(val hundredths: Int) {
    override fun equals(other: Any?): Boolean = other is InterestRate && other.hundredths == hundredths
    override fun hashCode(): Int = hundredths

    override fun toString(): String {
        val whole = hundredths / 100
        val fraction = hundredths % 100
        return when {
            fraction == 0 -> "$whole"
            fraction % 10 == 0 -> "$whole.${fraction / 10}"
            else -> "$whole.${fraction.toString().padStart(2, '0')}"
        }
    }

    companion object {
        private val pattern = Regex("""^(-?)(\d+)(?:\.(\d+))?$""")

        fun parse(text: String): InterestRate {
            val match = pattern.matchEntire(text.trim()) ?: fail(DomainError.RateOutOfRange)
            val (sign, wholeText, fractionText) = match.destructured
            if (sign == "-") fail(DomainError.RateOutOfRange)
            if (fractionText.length > 2) fail(DomainError.RateTooManyDecimals)
            val whole = wholeText.toIntOrNull() ?: fail(DomainError.RateOutOfRange)
            if (whole > 100) fail(DomainError.RateOutOfRange)
            val hundredths = whole * 100 + fractionText.padEnd(2, '0').toInt()
            if (hundredths > 10_000) fail(DomainError.RateOutOfRange)
            return InterestRate(hundredths)
        }
    }
}
