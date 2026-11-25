package com.accountingapp.domain.money

/**
 * The currency of an account, in the order of the dropdown. An amount is a whole number of the smallest unit:
 * 1 for an integer currency (TWD, JPY, KRW), 0.01 for the others, so amounts stay exact.
 */
enum class Currency(val decimals: Int) {
    TWD(0), USD(2), JPY(0), EUR(2), CNY(2), HKD(2), KRW(0), GBP(2), AUD(2), SGD(2), THB(2);

    val isInteger: Boolean get() = decimals == 0

    /** Every currency except TWD. */
    val isForeign: Boolean get() = this != TWD

    /** How many smallest units make 1 of the currency: 10 to the power of [decimals], so 1 or 100. */
    val minorPerUnit: Long get() {
        var result = 1L
        repeat(decimals) { result *= 10 }
        return result
    }
}
