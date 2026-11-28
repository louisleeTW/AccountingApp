package com.accountingapp.domain.account

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate

enum class AccountType { CURRENT, FIXED_DEPOSIT, CASH, POINTS }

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
    /** The unit of a points account (1 to 5 characters, trimmed), for example 點 or 哩. Null for every other type. */
    val pointsUnit: String? = null,
    /** The initial points of a points account, 0 to 999,999,999 whole points. Null for every other type. */
    val initialPoints: Long? = null,
) {
    /**
     * A points account has no currency: [currency] holds the neutral TWD only because every account row has one, and
     * [initialBalance] is 0, [initialRate] and [minimumBalance] are null.
     */
    val isPoints: Boolean get() = type == AccountType.POINTS
}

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
