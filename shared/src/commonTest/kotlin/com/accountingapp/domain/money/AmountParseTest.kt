package com.accountingapp.domain.money

import kotlin.test.Test
import kotlin.test.assertEquals

class AmountParseTest {
    private fun parse(text: String, currency: Currency, min: Long = -AmountLimits.maxInput(currency)) =
        parseAmount(text, currency, min, AmountLimits.maxInput(currency))

    private fun invalid(problem: AmountProblem) = AmountParse.Invalid(problem)

    @Test
    fun integerCurrencyReadsAWholeNumberAndIgnoresCommasAndSpaces() {
        assertEquals(AmountParse.Value(1_200), parse(" 1,200 ", Currency.TWD))
        assertEquals(AmountParse.Value(-999_999_999), parse("-999,999,999", Currency.JPY))
        assertEquals(AmountParse.Value(0), parse("0", Currency.KRW))
    }

    @Test
    fun integerCurrencyRefusesAnyDecimalPointOrNonNumber() {
        assertEquals(invalid(AmountProblem.NotInteger), parse("10.5", Currency.TWD))
        assertEquals(invalid(AmountProblem.NotInteger), parse("10.", Currency.TWD))
        assertEquals(invalid(AmountProblem.NotInteger), parse("100.50", Currency.JPY))
        assertEquals(invalid(AmountProblem.NotInteger), parse("abc", Currency.KRW))
        assertEquals(invalid(AmountProblem.NotInteger), parse("-", Currency.TWD))
    }

    @Test
    fun integerCurrencyRefusesAValueOutsideTheRange() {
        assertEquals(invalid(AmountProblem.OutOfRange), parse("1,000,000,000", Currency.TWD))
        assertEquals(invalid(AmountProblem.OutOfRange), parse("-1,000,000,000", Currency.TWD))
        assertEquals(invalid(AmountProblem.OutOfRange), parse("99999999999999999999", Currency.TWD))
    }

    @Test
    fun decimalCurrencyReadsUpToTwoDecimalsAsExactSmallestUnits() {
        assertEquals(AmountParse.Value(10_000), parse("100.00", Currency.USD))
        assertEquals(AmountParse.Value(10_050), parse("100.5", Currency.USD))
        assertEquals(AmountParse.Value(1_000), parse("10", Currency.EUR))
        assertEquals(AmountParse.Value(1_000), parse("10.", Currency.EUR))
        assertEquals(AmountParse.Value(50), parse(".5", Currency.EUR))
        assertEquals(AmountParse.Value(-5), parse("-0.05", Currency.GBP))
        assertEquals(AmountParse.Value(123_456), parse("1,234.56", Currency.CNY))
    }

    @Test
    fun decimalCurrencyRefusesMoreThanTwoDecimalsAndNonNumbers() {
        assertEquals(invalid(AmountProblem.TooManyDecimals), parse("10.555", Currency.USD))
        assertEquals(invalid(AmountProblem.TooManyDecimals), parse("10.500", Currency.USD))
        assertEquals(invalid(AmountProblem.TooManyDecimals), parse("abc", Currency.USD))
        assertEquals(invalid(AmountProblem.TooManyDecimals), parse(".", Currency.USD))
        assertEquals(invalid(AmountProblem.TooManyDecimals), parse("1.2.3", Currency.USD))
    }

    @Test
    fun decimalCurrencyChecksTheDecimalsBeforeTheRange() {
        assertEquals(invalid(AmountProblem.TooManyDecimals), parse("1,000,000,000.555", Currency.USD))
    }

    @Test
    fun decimalCurrencyRefusesAValueOutsideTheRangeAndAcceptsTheEdges() {
        assertEquals(AmountParse.Value(99_999_999_999), parse("999,999,999.99", Currency.USD))
        assertEquals(AmountParse.Value(-99_999_999_999), parse("-999,999,999.99", Currency.USD))
        assertEquals(invalid(AmountProblem.OutOfRange), parse("1,000,000,000.00", Currency.USD))
        assertEquals(invalid(AmountProblem.OutOfRange), parse("-1,000,000,000", Currency.USD))
    }

    @Test
    fun theLowerBoundOfTheCallerIsChecked() {
        assertEquals(invalid(AmountProblem.OutOfRange), parse("-1", Currency.TWD, min = 0))
        assertEquals(invalid(AmountProblem.OutOfRange), parse("-0.01", Currency.USD, min = 0))
        assertEquals(AmountParse.Value(0), parse("-0", Currency.TWD, min = 0))
    }

    @Test
    fun theRangeOfTheCallerAloneDecidesTheLimitsAndOnlyAnOverflowIsRefusedBeforeIt() {
        assertEquals(AmountParse.Value(1_000_000_000), parseAmount("1,000,000,000", Currency.TWD, 0L, 5_000_000_000L))
        assertEquals(AmountParse.Value(100_000_000_099), parseAmount("1,000,000,000.99", Currency.USD, 0L, 200_000_000_000L))
        assertEquals(invalid(AmountProblem.OutOfRange), parseAmount("2,000,000,001", Currency.TWD, 0L, 2_000_000_000L))
        val biggestWhole = "92,233,720,368,547,757"
        assertEquals(
            AmountParse.Value(9_223_372_036_854_775_700L),
            parseAmount(biggestWhole, Currency.USD, 0L, Long.MAX_VALUE),
        )
        assertEquals(
            AmountParse.Value(9_223_372_036_854_775_800L),
            parseAmount("92,233,720,368,547,758", Currency.USD, 0L, Long.MAX_VALUE),
        )
        assertEquals(
            AmountParse.Value(Long.MAX_VALUE),
            parseAmount("92,233,720,368,547,758.07", Currency.USD, 0L, Long.MAX_VALUE),
        )
        assertEquals(invalid(AmountProblem.OutOfRange), parseAmount("92,233,720,368,547,758.08", Currency.USD, 0L, Long.MAX_VALUE))
        assertEquals(AmountParse.Value(Long.MAX_VALUE), parseAmount("9,223,372,036,854,775,807", Currency.TWD, 0L, Long.MAX_VALUE))
        assertEquals(invalid(AmountProblem.OutOfRange), parseAmount("9,223,372,036,854,775,808", Currency.TWD, 0L, Long.MAX_VALUE))
    }

    @Test
    fun aValueThatDoesNotFitInALongIsRefusedEvenWhenItsWrappedValueIsInsideTheRange() {
        // The full Long range, so that only the overflow check can refuse these values.
        val min = Long.MIN_VALUE
        val max = Long.MAX_VALUE
        // 92,233,720,368,547,758.08 is Long.MAX_VALUE + 1 smallest units; it wraps to Long.MIN_VALUE.
        assertEquals(invalid(AmountProblem.OutOfRange), parseAmount("92,233,720,368,547,758.08", Currency.USD, min, max))
        // 2^62 units of 100 wrap to 0.
        assertEquals(invalid(AmountProblem.OutOfRange), parseAmount("4,611,686,018,427,387,904", Currency.USD, 0L, max))
        // These units of 100 wrap to 84.
        assertEquals(invalid(AmountProblem.OutOfRange), parseAmount("184,467,440,737,095,517", Currency.USD, min, max))
    }

    @Test
    fun blankTextIsBlank() {
        assertEquals(AmountParse.Blank, parse("", Currency.TWD))
        assertEquals(AmountParse.Blank, parse("  ,", Currency.USD))
    }
}
