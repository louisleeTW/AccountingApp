package com.accountingapp.domain.money

import com.accountingapp.domain.account.Currency

/** The text of an amount. [minor] is a whole number of the smallest unit of the currency. */
object MoneyFormat {
    /**
     * TWD: `NT$ 1,200`, `-NT$ 1,200`. A foreign currency: the code, one space, and the amount with thousands separators,
     * 2 decimals for a decimal currency and none for JPY and KRW: `USD 1,234.56`, `-USD 1,234.56`, `JPY 12,000`.
     */
    fun format(minor: Long, currency: Currency): String {
        val prefix = if (currency == Currency.TWD) "NT$" else currency.name
        val sign = if (minor < 0) "-" else ""
        return "$sign$prefix ${digitsOf(minor, currency, grouped = true)}"
    }

    /** The text for an input field: the decimals of the currency, no thousands separators, a minus sign for a negative amount. */
    fun plain(minor: Long, currency: Currency): String =
        (if (minor < 0) "-" else "") + digitsOf(minor, currency, grouped = false)

    private fun digitsOf(minor: Long, currency: Currency, grouped: Boolean): String {
        val digits = minor.toString().removePrefix("-").padStart(currency.decimals + 1, '0')
        val whole = digits.dropLast(currency.decimals)
        val fraction = digits.takeLast(currency.decimals)
        val shownWhole = if (grouped) whole.reversed().chunked(3).joinToString(",").reversed() else whole
        return if (currency.decimals == 0) shownWhole else "$shownWhole.$fraction"
    }
}
