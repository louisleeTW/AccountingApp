package com.accountingapp.domain.money

import com.accountingapp.domain.account.Currency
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
    fun blankTextIsBlank() {
        assertEquals(AmountParse.Blank, parse("", Currency.TWD))
        assertEquals(AmountParse.Blank, parse("  ,", Currency.USD))
    }
}
