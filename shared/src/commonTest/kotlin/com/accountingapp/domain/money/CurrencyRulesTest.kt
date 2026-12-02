package com.accountingapp.domain.money

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CurrencyRulesTest {
    @Test
    fun theCurrencyListIsTwdThenTheTenForeignCurrenciesOfTheSpecification() {
        assertEquals(
            listOf("TWD", "USD", "JPY", "EUR", "CNY", "HKD", "KRW", "GBP", "AUD", "SGD", "THB"),
            Currency.entries.map { it.name },
        )
    }

    @Test
    fun twdJpyAndKrwAreIntegerCurrenciesWithSmallestUnitOne() {
        for (currency in listOf(Currency.TWD, Currency.JPY, Currency.KRW)) {
            assertTrue(currency.isInteger, currency.name)
            assertEquals(0, currency.decimals, currency.name)
            assertEquals(1L, currency.minorPerUnit, currency.name)
        }
    }

    @Test
    fun theOtherCurrenciesAllowTwoDecimalsWithSmallestUnitOneHundredth() {
        val decimal = Currency.entries - setOf(Currency.TWD, Currency.JPY, Currency.KRW)

        assertEquals(8, decimal.size)
        for (currency in decimal) {
            assertFalse(currency.isInteger, currency.name)
            assertEquals(2, currency.decimals, currency.name)
            assertEquals(100L, currency.minorPerUnit, currency.name)
        }
    }

    @Test
    fun theSmallestUnitIsTenToThePowerOfTheDecimalsOfEveryCurrency() {
        for (currency in Currency.entries) {
            var expected = 1L
            repeat(currency.decimals) { expected *= 10 }
            assertEquals(expected, currency.minorPerUnit, currency.name)
        }
    }

    @Test
    fun onlyTwdIsNotAForeignCurrency() {
        assertFalse(Currency.TWD.isForeign)
        assertTrue((Currency.entries - Currency.TWD).all { it.isForeign })
    }

    @Test
    fun theLargestInputIsNineHundredNinetyNineMillionPlusTheLargestFractionOfTheCurrency() {
        assertEquals(999_999_999L, AmountLimits.maxInput(Currency.TWD))
        assertEquals(999_999_999L, AmountLimits.maxInput(Currency.JPY))
        assertEquals(99_999_999_999L, AmountLimits.maxInput(Currency.USD))
    }

    @Test
    fun theLargestFeeIs999999999WholeUnitsInEveryCurrencyWithTheDecimalsOfTheCurrency() {
        assertEquals(999_999_999L, AmountLimits.maxFee(Currency.TWD))
        assertEquals(999_999_999L, AmountLimits.maxFee(Currency.JPY))
        assertEquals(99_999_999_900L, AmountLimits.maxFee(Currency.USD))
    }
}
