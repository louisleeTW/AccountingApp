package com.accountingapp.domain.money

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The exact arithmetic between a foreign amount, a rate and a TWD amount. */
class TwdConversionTest {
    private fun rate(text: String) = ExchangeRate.parse(text)

    /**
     * A stored rate of [whole] units, above the limit of the text rule (9,999.999999). The arithmetic must stay exact and
     * never wrap for such a value, because a database can hold one that was not made by the text rule.
     */
    private fun storedRate(whole: Long) = ExchangeRate.ofMicros(whole * 1_000_000L)

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    @Test
    fun aTwdAmountIsItsOwnTwdValue() {
        assertEquals(1_200L, TwdConversion.toTwd(1_200, Currency.TWD, null))
        assertEquals(-1_200L, TwdConversion.toTwd(-1_200, Currency.TWD, null))
    }

    @Test
    fun aForeignAmountTimesTheRateRoundsHalfUpToAnInteger() {
        // USD 30.00 x 32.15 = 964.5
        assertEquals(965L, TwdConversion.toTwd(3_000, Currency.USD, rate("32.15")))
        // JPY 5 x 0.5 = 2.5, JPY 1 x 0.4 = 0.4, JPY 1 x 0.5 = 0.5
        assertEquals(3L, TwdConversion.toTwd(5, Currency.JPY, rate("0.5")))
        assertEquals(0L, TwdConversion.toTwd(1, Currency.JPY, rate("0.4")))
        assertEquals(1L, TwdConversion.toTwd(1, Currency.JPY, rate("0.5")))
    }

    @Test
    fun aNegativeValueRoundsTheHalfAwayFromZero() {
        // -JPY 2,500 x 0.2150 = -537.5
        assertEquals(-538L, TwdConversion.toTwd(-2_500, Currency.JPY, rate("0.2150")))
        assertEquals(538L, TwdConversion.toTwd(2_500, Currency.JPY, rate("0.2150")))
        // -2.5 and -0.4
        assertEquals(-3L, TwdConversion.toTwd(-5, Currency.JPY, rate("0.5")))
        assertEquals(0L, TwdConversion.toTwd(-2, Currency.JPY, rate("0.2")))
    }

    @Test
    fun aZeroAmountHasAZeroValue() {
        assertEquals(0L, TwdConversion.toTwd(0, Currency.USD, storedRate(9_000_000_000_000)))
    }

    @Test
    fun aForeignAmountWithoutARateIsRefused() {
        assertEquals(DomainError.RecordRateRequired, errorOf { TwdConversion.toTwd(100, Currency.USD, null) })
    }

    @Test
    fun theProductThatWrapsA64BitIntegerStillGivesTheExactValue() {
        // JPY 999,999,999 x 9,000,000.000000: the product in millionths is 9e21, far above the 64-bit limit.
        assertEquals(8_999_999_991_000_000L, TwdConversion.toTwd(999_999_999, Currency.JPY, storedRate(9_000_000)))
        // USD 999,999,999.99 x 90,000,000: the product in cents and millionths is 9e24.
        assertEquals(89_999_999_999_100_000L, TwdConversion.toTwd(99_999_999_999, Currency.USD, storedRate(90_000_000)))
        assertEquals(-89_999_999_999_100_000L, TwdConversion.toTwd(-99_999_999_999, Currency.USD, storedRate(90_000_000)))
    }

    @Test
    fun theLargestAmountAtTheLargestRateIsAnOutOfRangeErrorNotAWrappedValue() {
        // 99,999,999,999 cents x 9e18 millionths is about 9e29; the exact value is far above the 64-bit limit.
        assertEquals(
            DomainError.TwdValueOutOfRange,
            errorOf { TwdConversion.toTwd(99_999_999_999, Currency.USD, storedRate(9_000_000_000_000)) },
        )
        assertEquals(
            DomainError.TwdValueOutOfRange,
            errorOf { TwdConversion.toTwd(-99_999_999_999, Currency.USD, storedRate(9_000_000_000_000)) },
        )
        assertEquals(
            DomainError.TwdValueOutOfRange,
            errorOf { TwdConversion.toTwd(999_999_999, Currency.JPY, storedRate(9_000_000_000_000)) },
        )
    }

    @Test
    fun aValueOfExactlyTwoToThePowerSixtyFourIsRefusedWhereTheWrappedProductIsZero() {
        // 2^29 x 2^35 = 2^64. The 64-bit product in millionths is a multiple of 2^64, so a wrapping product gives 0.
        val error = errorOf { TwdConversion.toTwd(536_870_912, Currency.JPY, storedRate(34_359_738_368)) }

        assertEquals(DomainError.TwdValueOutOfRange, error)
    }

    @Test
    fun theValueOfExactlyTheLargest64BitIntegerFitsAndOneUnitMoreIsRefused() {
        // JPY 1,000,000 x 9,223,372,036,854.775807 = 9,223,372,036,854,775,807 exactly
        val largestRate = ExchangeRate.ofMicros(Long.MAX_VALUE)

        assertEquals(Long.MAX_VALUE, TwdConversion.toTwd(1_000_000, Currency.JPY, largestRate))
        assertEquals(-Long.MAX_VALUE, TwdConversion.toTwd(-1_000_000, Currency.JPY, largestRate))
        assertEquals(DomainError.TwdValueOutOfRange, errorOf { TwdConversion.toTwd(1_000_001, Currency.JPY, largestRate) })
    }

    @Test
    fun aTwdAmountConvertsToTheForeignAmountInAtTheRate() {
        // NT$ 3,215 / 32.15 = USD 100.00
        assertEquals(10_000L, TwdConversion.fromTwd(3_215, Currency.USD, rate("32.15")))
        // NT$ 1,000 / 0.2150 = JPY 4,651.16..., rounded half up
        assertEquals(4_651L, TwdConversion.fromTwd(1_000, Currency.JPY, rate("0.2150")))
        // NT$ 1 / 2 = JPY 0.5 rounds up; NT$ 1 / 3 = JPY 0.33 rounds down
        assertEquals(1L, TwdConversion.fromTwd(1, Currency.JPY, rate("2")))
        assertEquals(0L, TwdConversion.fromTwd(1, Currency.JPY, rate("3")))
    }

    @Test
    fun aConversionAtTheSmallestRateKeepsTheExactLargeResult() {
        // NT$ 999,999,999 / 0.000001 = 999,999,999,000,000 USD = 99,999,999,900,000,000 cents
        assertEquals(99_999_999_900_000_000L, TwdConversion.fromTwd(999_999_999, Currency.USD, rate("0.000001")))
    }

    @Test
    fun aTwdAmountTooLargeToConvertInA64BitIntegerIsAnOutOfRangeError() {
        assertEquals(
            DomainError.ConversionOutOfRange,
            errorOf { TwdConversion.fromTwd(100_000_000_000, Currency.USD, rate("32.15")) },
        )
    }

    @Test
    fun theRateAfterAChangedAmountInIsTheTwdAmountDividedByTheForeignAmountToSixDecimals() {
        // 3,215 / 99.50 = 32.311557...
        val recalculated = TwdConversion.rateOf(3_215, 9_950, Currency.USD)

        assertEquals(32_311_558L, recalculated!!.micros)
        assertEquals("32.311558", recalculated.toString())
        assertEquals(rate("32.15"), TwdConversion.rateOf(3_215, 10_000, Currency.USD))
        assertEquals(rate("0.215"), TwdConversion.rateOf(215, 1_000, Currency.JPY))
    }

    @Test
    fun aRateAtAHalfOfTheSixthDecimalRoundsUp() {
        // 1 / 2,000,000 = 0.0000005 exactly: the tie goes up
        assertEquals("0.000001", TwdConversion.rateOf(1, 2_000_000, Currency.JPY)!!.toString())
        // 1,000 / 3.00 = 333.3333333...; 2,000 / 3.00 = 666.6666666...
        assertEquals("333.333333", TwdConversion.rateOf(1_000, 300, Currency.USD)!!.toString())
        assertEquals("666.666667", TwdConversion.rateOf(2_000, 300, Currency.USD)!!.toString())
        // 1 / 3,000,000 = 0.00000033: below the tie, the rate is 0
        assertNull(TwdConversion.rateOf(1, 3_000_000, Currency.JPY))
    }

    @Test
    fun aRateThatRoundsToZeroIsNull() {
        assertNull(TwdConversion.rateOf(1, 999_999_999, Currency.JPY))
    }

    @Test
    fun aRateFromAnAmountTooLargeForA64BitIntegerIsAnOutOfRangeError() {
        assertEquals(
            DomainError.ConversionOutOfRange,
            errorOf { TwdConversion.rateOf(100_000_000_000_000, 100, Currency.USD) },
        )
    }
}
