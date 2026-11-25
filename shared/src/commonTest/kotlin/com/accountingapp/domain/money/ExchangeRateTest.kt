package com.accountingapp.domain.money

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ExchangeRateTest {
    private fun errorOf(text: String): DomainError = assertFailsWith<DomainException> { ExchangeRate.parse(text) }.error

    @Test
    fun rateKeepsEveryDigitUpToSixDecimalsExactly() {
        assertEquals(31_000_000L, ExchangeRate.parse("31.00").micros)
        assertEquals(32_311_558L, ExchangeRate.parse("32.311558").micros)
        assertEquals(215_000L, ExchangeRate.parse("0.2150").micros)
        assertEquals(1L, ExchangeRate.parse("0.000001").micros)
        assertEquals(31_500_000L, ExchangeRate.parse(" 31.5 ").micros)
        assertEquals(1_031_000_000L, ExchangeRate.parse("1,031").micros)
    }

    @Test
    fun rateOfZeroNegativeOrNoNumberMustBeMoreThanZero() {
        assertEquals(DomainError.InitialRateNotPositive, errorOf("0"))
        assertEquals(DomainError.InitialRateNotPositive, errorOf("0.000000"))
        assertEquals(DomainError.InitialRateNotPositive, errorOf("-31"))
        assertEquals(DomainError.InitialRateNotPositive, errorOf("abc"))
        assertEquals(DomainError.InitialRateNotPositive, errorOf(""))
        assertEquals(DomainError.InitialRateNotPositive, errorOf("."))
        assertEquals(DomainError.InitialRateNotPositive, errorOf("99999999999999999999"))
    }

    @Test
    fun rateWholePartIsLimitedSoTheMillionthsFitInALong() {
        assertEquals(9_000_000_000_000_000_000L, ExchangeRate.parse("9000000000000").micros)
        assertEquals(DomainError.InitialRateNotPositive, errorOf("9000000000001"))
        assertEquals(DomainError.InitialRateNotPositive, errorOf("9223372036855"))
    }

    @Test
    fun rateWithMoreThanSixDecimalsIsRefused() {
        assertEquals(DomainError.InitialRateTooManyDecimals, errorOf("31.0000001"))
        assertEquals(DomainError.InitialRateTooManyDecimals, errorOf("0.0000000"))
    }

    @Test
    fun rateTextShowsAtLeastTwoDecimalsAndDropsOtherTrailingZeros() {
        assertEquals("31.00", ExchangeRate.parse("31").toString())
        assertEquals("31.50", ExchangeRate.parse("31.5").toString())
        assertEquals("0.215", ExchangeRate.parse("0.2150").toString())
        assertEquals("32.311558", ExchangeRate.parse("32.311558").toString())
        assertEquals("0.000001", ExchangeRate.parse("0.000001").toString())
    }

    @Test
    fun ratesWithTheSameValueAreEqualAndTheTextRoundTrips() {
        assertEquals(ExchangeRate.parse("31"), ExchangeRate.parse("31.000000"))
        assertEquals(ExchangeRate.parse("0.2150"), ExchangeRate.parse(ExchangeRate.parse("0.2150").toString()))
    }

    @Test
    fun aStoredValueOfZeroOrLessIsNotARate() {
        assertEquals(31_000_000L, ExchangeRate.ofMicros(31_000_000L).micros)
        assertEquals(DomainError.InitialRateNotPositive, assertFailsWith<DomainException> { ExchangeRate.ofMicros(0) }.error)
        assertEquals(DomainError.InitialRateNotPositive, assertFailsWith<DomainException> { ExchangeRate.ofMicros(-1) }.error)
    }
}
