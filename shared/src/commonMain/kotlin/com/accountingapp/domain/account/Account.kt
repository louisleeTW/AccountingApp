package com.accountingapp.domain.account

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.ExchangeRate

enum class AccountType { CURRENT, FIXED_DEPOSIT, CASH }

/**
 * The currency of an account, in the order of the dropdown. An amount is a whole number of the smallest unit:
 * 1 for an integer currency (TWD, JPY, KRW), 0.01 for the others, so amounts stay exact.
 */
enum class Currency(val decimals: Int) {
    TWD(0), USD(2), JPY(0), EUR(2), CNY(2), HKD(2), KRW(0), GBP(2), AUD(2), SGD(2), THB(2);

    val isInteger: Boolean get() = decimals == 0

    /** Every currency except TWD. */
    val isForeign: Boolean get() = this != TWD

    /** How many smallest units make 1 of the currency: 1 or 100. */
    val minorPerUnit: Long get() = if (decimals == 0) 1L else 100L
}

data class Account(
    val id: String,
    val name: String,
    val type: AccountType,
    /** In the smallest unit of [currency] (whole dollars for TWD, cents for USD). Can be negative. */
    val initialBalance: Long,
    val maturityDate: CalendarDate? = null,
    val interestRate: InterestRate? = null,
    val archived: Boolean = false,
    val currency: Currency = Currency.TWD,
    /** In the smallest unit of [currency], 0 to 999,999,999 whole units. Null means no minimum balance. Only a warning; it blocks nothing. */
    val minimumBalance: Long? = null,
    /** 1 unit of [currency] = this many TWD. Only for a foreign currency; null for a TWD account. */
    val initialRate: ExchangeRate? = null,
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
