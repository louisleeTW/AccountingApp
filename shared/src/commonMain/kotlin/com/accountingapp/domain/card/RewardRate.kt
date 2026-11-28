package com.accountingapp.domain.card

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.fail

/**
 * The reward rate of a card in percent: above 0 and at most 100, at most two decimals. It is kept in hundredths of a
 * percent, so 1.5 % is 150.
 */
class RewardRate private constructor(val hundredths: Int) {
    override fun equals(other: Any?): Boolean = other is RewardRate && other.hundredths == hundredths
    override fun hashCode(): Int = hundredths

    /** The percent text without trailing zeros: `1.5`, `1`, `0.05`, `12.34`. */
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
        private const val MAX_HUNDREDTHS = 10_000
        private val pattern = Regex("""^(\d*)(?:\.(\d*))?$""")

        fun ofHundredths(hundredths: Int): RewardRate {
            require(hundredths in 1..MAX_HUNDREDTHS) { "A reward rate is 0.01 to 100 percent: $hundredths hundredths" }
            return RewardRate(hundredths)
        }

        /**
         * Reads the percent that the user typed (spaces around it are ignored). The range is checked before the
         * decimals: 0 or below, above 100, and text that is no number give [DomainError.RewardRateOutOfRange]; a value
         * in range with more than two decimals gives [DomainError.RewardRateTooManyDecimals].
         */
        fun parse(text: String): RewardRate {
            val match = pattern.matchEntire(text.trim()) ?: fail(DomainError.RewardRateOutOfRange)
            val wholeText = match.groupValues[1]
            val fractionText = match.groupValues[2]
            if (wholeText.isEmpty() && fractionText.isEmpty()) fail(DomainError.RewardRateOutOfRange)
            val whole = if (wholeText.isEmpty()) 0L else wholeText.toLongOrNull() ?: fail(DomainError.RewardRateOutOfRange)
            if (whole > 100) fail(DomainError.RewardRateOutOfRange)
            // The first two decimals give the hundredths; any digit after them is "too many", unless the range fails first.
            val firstTwo = fractionText.take(2).padEnd(2, '0').toInt()
            val hundredths = (whole * 100 + firstTwo).toInt()
            val allZero = hundredths == 0 && fractionText.all { it == '0' }
            if (allZero || hundredths > MAX_HUNDREDTHS) fail(DomainError.RewardRateOutOfRange)
            val beyondHundredths = fractionText.drop(2)
            // 100.001 is above 100 although the first two decimals say 100.00.
            if (hundredths == MAX_HUNDREDTHS && beyondHundredths.any { it != '0' }) fail(DomainError.RewardRateOutOfRange)
            if (beyondHundredths.isNotEmpty()) fail(DomainError.RewardRateTooManyDecimals)
            return RewardRate(hundredths)
        }
    }
}
