package com.accountingapp.domain.rate

/**
 * Reads the decimal text of a rate (`32.985`, `1.5e-5`) exactly and rounds it to 6 decimals, .5 up, without a
 * floating-point type. Returns the rate in millionths, `null` when the text is no non-negative number or when the
 * millionths do not fit in a `Long`.
 */
internal fun roundedRateMicros(text: String): Long? {
    val match = Regex("""^(\d*)(?:\.(\d*))?(?:[eE]([+-]?\d+))?$""").matchEntire(text.trim()) ?: return null
    val (wholeText, fractionText, exponentText) = match.destructured
    if (wholeText.isEmpty() && fractionText.isEmpty()) return null
    val exponent = if (exponentText.isEmpty()) 0 else exponentText.toIntOrNull() ?: return null
    if (exponent > MAX_EXPONENT || exponent < -MAX_EXPONENT) return null
    val digits = (wholeText + fractionText).trimStart('0')
    if (digits.isEmpty()) return 0L
    // value = digits x 10^-scale; the millionths are digits x 10^(6 - scale).
    val shift = DECIMALS - (fractionText.length - exponent)
    if (shift >= 0) return (digits + "0".repeat(shift)).toLongOrNull()
    val dropped = -shift
    if (dropped > digits.length) return 0L
    val kept = digits.dropLast(dropped).ifEmpty { "0" }.toLongOrNull() ?: return null
    val roundsUp = digits[digits.length - dropped] >= '5'
    return if (roundsUp) kept.takeIf { it < Long.MAX_VALUE }?.plus(1) else kept
}

private const val DECIMALS = 6
private const val MAX_EXPONENT = 1000
