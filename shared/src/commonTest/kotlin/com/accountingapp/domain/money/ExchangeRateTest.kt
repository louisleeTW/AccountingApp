package com.accountingapp.domain.money

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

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
    }

    @Test
    fun theLimitOfARateIs9999point999999AndItselfIsValid() {
        assertEquals(9_999_999_999L, ExchangeRate.MAX_MICROS)
        assertEquals(9_999_999_999L, ExchangeRate.parse("9999.999999").micros)
        assertEquals(9_999_999_999L, ExchangeRate.parse("9,999.999999").micros)
        assertEquals(10_000_000_000L - 1_000_000L, ExchangeRate.parse("9999").micros)
    }

    @Test
    fun aRateAboveTheLimitIsRefusedWithItsOwnError() {
        listOf("10000", "10,000.000000", "10000.000001", "9,999,999", "9000000000000", "9223372036855", "99999999999999999999")
            .forEach { assertEquals(DomainError.ExchangeRateTooLarge, errorOf(it), it) }
    }

    @Test
    fun moreThanSixDecimalsIsStillTheErrorOfTooManyDecimalsAtTheLimit() {
        assertEquals(DomainError.InitialRateTooManyDecimals, errorOf("9999.9999991"))
        assertEquals(DomainError.InitialRateTooManyDecimals, errorOf("10000.0000001"))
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
        // A stored value is read as it is, also above the limit of the text rule.
        assertEquals(ExchangeRate.MAX_MICROS + 1, ExchangeRate.ofMicros(ExchangeRate.MAX_MICROS + 1).micros)
        assertEquals("10000.00", ExchangeRate.ofMicros(ExchangeRate.MAX_MICROS + 1).toString())
        assertEquals(DomainError.InitialRateNotPositive, assertFailsWith<DomainException> { ExchangeRate.ofMicros(0) }.error)
        assertEquals(DomainError.InitialRateNotPositive, assertFailsWith<DomainException> { ExchangeRate.ofMicros(-1) }.error)
    }

    // ---- case INVAL-005: the four steps with the exact texts and values of the case ----

    @Test
    fun step1TheTextsUpToTheLimitGiveTheirMillionths() {
        assertEquals(9_999_999_999L, ExchangeRate.parse("9999.999999").micros)
        assertEquals(9_999_999_998L, ExchangeRate.parse("9999.999998").micros)
        assertEquals(1_000_000L, ExchangeRate.parse("1").micros)
        assertEquals(32_500_000L, ExchangeRate.parse("32.5").micros)
        assertEquals(1L, ExchangeRate.parse("0.000001").micros)
    }

    @Test
    fun step2EachTextAboveTheLimitIsRefusedAsAboveTheLimit() {
        listOf("10000", "10000.000000", "10000.000001", "9999999", "9000000000000")
            .forEach { assertEquals(DomainError.ExchangeRateTooLarge, errorOf(it), it) }
    }

    @Test
    fun step3MoreThanSixDecimalsGivesTheRefusalOfTooManyDecimalsAndNeverTheLimitRefusal() {
        listOf("9999.9999991", "1.1234567", "0.0000001").forEach {
            assertEquals(DomainError.InitialRateTooManyDecimals, errorOf(it), it)
            assertNotEquals(DomainError.ExchangeRateTooLarge, errorOf(it), it)
        }
    }

    @Test
    fun step4ZeroNegativeAndEmptyKeepTheirRefusalsAndNeverTheLimitRefusal() {
        listOf("0", "-1", "").forEach {
            assertEquals(DomainError.InitialRateNotPositive, errorOf(it), "[$it]")
            assertNotEquals(DomainError.ExchangeRateTooLarge, errorOf(it), "[$it]")
        }
    }

    // ---- case DATA-002, step 1 ----

    @Test
    fun ofMicrosKeepsTheMillionthsOfTheLimitAndOfTheValueAboveItAndRefusesNeither() {
        assertEquals(10_000_000_000L, ExchangeRate.ofMicros(10_000_000_000L).micros)
        assertEquals(9_999_999_999L, ExchangeRate.ofMicros(9_999_999_999L).micros)
    }
}
