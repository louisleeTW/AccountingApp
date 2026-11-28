package com.accountingapp.domain.money

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.fail

/**
 * The exact arithmetic between an amount of a foreign currency, an [ExchangeRate] and an amount of TWD.
 * All values are whole numbers of the smallest unit (cents, or yen). A foreign amount in cents times a rate in
 * millionths needs up to 126 bits, so the product is never held in a `Long`: a result that fits is exact, and
 * a result that does not fit is a [DomainError], never a wrapped value.
 */
object TwdConversion {
    private const val MICROS_PER_UNIT = 1_000_000L

    /**
     * The TWD value of [minor] in [currency] at [rate]: the amount itself for TWD, else amount x rate rounded to an
     * integer, half away from zero (.5 up for a positive amount, -537.5 gives -538). Fails with
     * [DomainError.RecordRateRequired] for a foreign amount without a rate, and with [DomainError.TwdValueOutOfRange]
     * when the value does not fit in a `Long`.
     */
    fun toTwd(minor: Long, currency: Currency, rate: ExchangeRate?): Long {
        if (currency == Currency.TWD) return minor
        val micros = (rate ?: fail(DomainError.RecordRateRequired)).micros
        return mulDivRound(minor, micros, currency.minorPerUnit * MICROS_PER_UNIT) ?: fail(DomainError.TwdValueOutOfRange)
    }

    /**
     * The TWD value of the fee of a transfer: [fee] for a source in TWD or no fee, else [fee] times [rate] rounded half up (see [toTwd]).
     * A fee above 0 of a foreign source without a [rate] fails with [DomainError.RecordRateRequired].
     */
    fun feeToTwd(fee: Long, sourceCurrency: Currency, rate: ExchangeRate?): Long = if (fee == 0L) 0 else toTwd(fee, sourceCurrency, rate)

    /**
     * The amount in [currency] that [twd] buys at [rate]: twd / rate, rounded half away from zero to the smallest unit
     * of [currency]. Fails with [DomainError.ConversionOutOfRange] when the numerator does not fit in a `Long`.
     */
    fun fromTwd(twd: Long, currency: Currency, rate: ExchangeRate): Long {
        val numerator = scaled(twd, currency) ?: fail(DomainError.ConversionOutOfRange)
        return divideRound(numerator, rate.micros)
    }

    /**
     * The rate after the foreign amount of a transfer changed: [twd] divided by the foreign amount ([foreignMinor] in
     * [currency]), rounded to 6 decimals, half up. Null when the result is 0 or less, or [foreignMinor] is 0 or less.
     * Fails with [DomainError.ConversionOutOfRange] when the numerator does not fit in a `Long`.
     */
    fun rateOf(twd: Long, foreignMinor: Long, currency: Currency): ExchangeRate? {
        if (twd <= 0 || foreignMinor <= 0) return null
        val numerator = scaled(twd, currency) ?: fail(DomainError.ConversionOutOfRange)
        val micros = divideRound(numerator, foreignMinor)
        return if (micros > 0) ExchangeRate.ofMicros(micros) else null
    }

    /** [amount] x smallest units per unit x 1,000,000, or null when that does not fit in a `Long`. */
    private fun scaled(amount: Long, currency: Currency): Long? {
        val factor = currency.minorPerUnit * MICROS_PER_UNIT
        if (amount > Long.MAX_VALUE / factor || amount < -(Long.MAX_VALUE / factor)) return null
        return amount * factor
    }

    /** [numerator] / [divisor], half away from zero. [divisor] is more than 0, and [numerator] is not `Long.MIN_VALUE`. */
    private fun divideRound(numerator: Long, divisor: Long): Long {
        val magnitude = if (numerator < 0) -numerator else numerator
        val quotient = magnitude / divisor
        val remainder = magnitude % divisor
        val rounded = if (remainder >= divisor - remainder) quotient + 1 else quotient
        return if (numerator < 0) -rounded else rounded
    }

    private const val LOW_32 = 0xFFFFFFFFuL

    /**
     * [a] x [b] / [divisor], rounded half away from zero, or null when the exact result is outside -Long.MAX_VALUE
     * to Long.MAX_VALUE. [b] is more than 0 and [divisor] is 1 to 4,294,967,295. The product is built from four
     * 32-bit limbs (up to 128 bits) and divided limb by limb, so no step wraps.
     */
    internal fun mulDivRound(a: Long, b: Long, divisor: Long): Long? {
        require(b > 0 && divisor in 1..0xFFFFFFFFL)
        val negative = a < 0
        val magnitude = if (negative) (0L - a).toULong() else a.toULong()
        val factor = b.toULong()
        val a0 = magnitude and LOW_32
        val a1 = magnitude shr 32
        val b0 = factor and LOW_32
        val b1 = factor shr 32
        val p00 = a0 * b0
        val p01 = a0 * b1
        val p10 = a1 * b0
        val p11 = a1 * b1
        val limb0 = p00 and LOW_32
        val sum1 = (p00 shr 32) + (p01 and LOW_32) + (p10 and LOW_32)
        val limb1 = sum1 and LOW_32
        val sum2 = (sum1 shr 32) + (p01 shr 32) + (p10 shr 32) + (p11 and LOW_32)
        val limb2 = sum2 and LOW_32
        val limb3 = ((sum2 shr 32) + (p11 shr 32)) and LOW_32

        val d = divisor.toULong()
        var remainder = 0UL
        val quotient = ULongArray(4)
        listOf(limb3, limb2, limb1, limb0).forEachIndexed { index, limb ->
            val current = (remainder shl 32) or limb
            quotient[index] = current / d
            remainder = current % d
        }
        if (quotient[0] != 0UL || quotient[1] != 0UL) return null
        var result = (quotient[2] shl 32) or quotient[3]
        if (remainder * 2UL >= d) {
            if (result == ULong.MAX_VALUE) return null
            result += 1UL
        }
        if (result > Long.MAX_VALUE.toULong()) return null
        return if (negative) -result.toLong() else result.toLong()
    }
}
