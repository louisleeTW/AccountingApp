package com.accountingapp.domain.money

import com.accountingapp.domain.Amounts

/** The limits of one amount that the user types, in the smallest unit of the currency. */
object AmountLimits {
    /** 999,999,999 for an integer currency, 999,999,999.99 for a decimal currency. */
    fun maxInput(currency: Currency): Long = Amounts.MAX_INPUT * currency.minorPerUnit + (currency.minorPerUnit - 1)

    /** The fee of a transfer (D-97): 999,999,999 whole units in every currency, with no decimals above it. */
    fun maxFee(currency: Currency): Long = Amounts.MAX_INPUT * currency.minorPerUnit
}

enum class AmountProblem {
    /** An integer currency got a decimal point or text that is no number. */
    NotInteger,

    /** A decimal currency got more than 2 decimals, or text that is no number. */
    TooManyDecimals,
    OutOfRange,
}

sealed class AmountParse {
    /** The exact amount in the smallest unit of the currency. */
    data class Value(val minor: Long) : AmountParse()
    data object Blank : AmountParse()
    data class Invalid(val problem: AmountProblem) : AmountParse()
}

internal val signedAmountTextPattern = Regex("""^(-?)(\d*)(?:\.(\d*))?$""")

/**
 * Reads the amount that the user typed for an account of [currency]. Spaces around the text and commas are ignored.
 * An integer currency takes no decimal point; a decimal currency takes at most 2 decimals. The format is checked
 * before the range. The result is within [min] to [max], in the smallest unit; only a value that does not fit in a
 * `Long` is refused before [min] and [max] are used.
 */
fun parseAmount(text: String, currency: Currency, min: Long, max: Long): AmountParse {
    val cleaned = text.trim().replace(",", "")
    if (cleaned.isEmpty()) return AmountParse.Blank
    val formatProblem = if (currency.isInteger) AmountProblem.NotInteger else AmountProblem.TooManyDecimals
    val match = signedAmountTextPattern.matchEntire(cleaned) ?: return AmountParse.Invalid(formatProblem)
    val (sign, wholeText, fractionText) = match.destructured
    val hasDecimalPoint = cleaned.contains('.')
    if (wholeText.isEmpty() && fractionText.isEmpty()) return AmountParse.Invalid(formatProblem)
    if (currency.isInteger && hasDecimalPoint) return AmountParse.Invalid(formatProblem)
    if (fractionText.length > currency.decimals) return AmountParse.Invalid(formatProblem)
    val whole = if (wholeText.isEmpty()) 0L else wholeText.toLongOrNull() ?: return AmountParse.Invalid(AmountProblem.OutOfRange)
    val fraction = if (currency.decimals == 0) 0L else fractionText.padEnd(currency.decimals, '0').toLong()
    if (whole > (Long.MAX_VALUE - fraction) / currency.minorPerUnit) return AmountParse.Invalid(AmountProblem.OutOfRange)
    val magnitude = whole * currency.minorPerUnit + fraction
    val minor = if (sign == "-") -magnitude else magnitude
    if (minor < min || minor > max) return AmountParse.Invalid(AmountProblem.OutOfRange)
    return AmountParse.Value(minor)
}
