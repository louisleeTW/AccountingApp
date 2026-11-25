package com.accountingapp.domain.money

import com.accountingapp.domain.account.Currency
import kotlin.test.Test
import kotlin.test.assertEquals

class MoneyFormatTest {
    @Test
    fun twdAmountShowsNtDollarSignAndThousandsSeparators() {
        assertEquals("NT$ 1,200", MoneyFormat.format(1_200, Currency.TWD))
        assertEquals("NT$ 0", MoneyFormat.format(0, Currency.TWD))
        assertEquals("NT$ 999,999,999", MoneyFormat.format(999_999_999, Currency.TWD))
    }

    @Test
    fun negativeTwdAmountPutsTheMinusSignBeforeTheSign() {
        assertEquals("-NT$ 1,200", MoneyFormat.format(-1_200, Currency.TWD))
    }

    @Test
    fun decimalForeignAmountShowsCodeAndAlwaysTwoDecimals() {
        assertEquals("USD 1,234.56", MoneyFormat.format(123_456, Currency.USD))
        assertEquals("USD 100.00", MoneyFormat.format(10_000, Currency.USD))
        assertEquals("EUR 0.05", MoneyFormat.format(5, Currency.EUR))
        assertEquals("GBP 0.00", MoneyFormat.format(0, Currency.GBP))
        assertEquals("THB 999,999,999.99", MoneyFormat.format(99_999_999_999, Currency.THB))
    }

    @Test
    fun negativeForeignAmountPutsTheMinusSignBeforeTheCode() {
        assertEquals("-USD 1,234.56", MoneyFormat.format(-123_456, Currency.USD))
        assertEquals("-USD 0.05", MoneyFormat.format(-5, Currency.USD))
    }

    @Test
    fun jpyAndKrwShowNoDecimals() {
        assertEquals("JPY 12,000", MoneyFormat.format(12_000, Currency.JPY))
        assertEquals("-KRW 3,500,000", MoneyFormat.format(-3_500_000, Currency.KRW))
    }

    @Test
    fun plainTextForAnInputFieldHasNoThousandsSeparatorsAndTheDecimalsOfTheCurrency() {
        assertEquals("1200", MoneyFormat.plain(1_200, Currency.TWD))
        assertEquals("-1200", MoneyFormat.plain(-1_200, Currency.JPY))
        assertEquals("100.00", MoneyFormat.plain(10_000, Currency.USD))
        assertEquals("-0.05", MoneyFormat.plain(-5, Currency.USD))
        assertEquals("1234.56", MoneyFormat.plain(123_456, Currency.EUR))
    }
}
