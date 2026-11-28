package com.accountingapp.domain.money

import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class MoneyFormatTest {
    @Test
    fun twdAmountShowsNtDollarSignAndThousandsSeparators() {
        assertEquals("NT$ 1,200", MoneyFormat.format(1_200, Currency.TWD))
        assertEquals("NT$ 0", MoneyFormat.format(0, Currency.TWD))
        assertEquals("NT$ 999,999,999", MoneyFormat.format(999_999_999, Currency.TWD))
    }

    @Test
    fun negativeTwdAmountPutsTheMinusSignBeforeTheNtDollarSign() {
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

    private fun usd(text: String): Long =
        assertIs<AmountParse.Value>(parseAmount(text, Currency.USD, Long.MIN_VALUE, Long.MAX_VALUE)).minor

    @Test
    fun sumsOfDecimalAmountsStayExactAndFormatWithTwoDecimals() {
        val tenCentsAndTwentyCents = usd("0.10") + usd("0.20")
        val largeAndOneCent = usd("1234567.89") + usd("0.01")

        assertEquals("USD 0.30", MoneyFormat.format(tenCentsAndTwentyCents, Currency.USD))
        assertEquals("USD 1,234,567.90", MoneyFormat.format(largeAndOneCent, Currency.USD))
        assertEquals(usd("0.30"), tenCentsAndTwentyCents)
    }

    @Test
    fun aStoredUsdBalanceOfTheLargestInputReadsBackExactlyAndFormatsWithGrouping() {
        val service = AccountService(InMemoryAccountRepository(), InMemoryPointsRecordRepository(), InMemoryCardRepository())
        val balance = usd("999999999.99")

        val created = service.create(
            "Big USD", AccountType.CURRENT, balance, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
        )

        val read = service.get(created.id)!!
        assertEquals(99_999_999_999L, read.initialBalance)
        assertEquals("USD 999,999,999.99", MoneyFormat.format(read.initialBalance, read.currency))
        assertEquals("999999999.99", MoneyFormat.plain(read.initialBalance, read.currency))
    }
}
