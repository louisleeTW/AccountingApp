package com.accountingapp.domain.money

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AccountCurrencyServiceTest {
    private val service = AccountService(InMemoryAccountRepository(), InMemoryPointsRecordRepository(), InMemoryCardRepository())

    private fun errorOf(block: () -> Unit): DomainError = assertFailsWith<DomainException>(block = block).error

    @Test
    fun anAccountIsTwdWithoutARateWhenNoCurrencyIsGiven() {
        val account = service.create("錢包", AccountType.CASH, 500)

        assertEquals(Currency.TWD, account.currency)
        assertNull(account.initialRate)
    }

    @Test
    fun aUsdAccountKeepsItsCurrencyBalanceInCentsAndInitialRate() {
        val account = service.create(
            "美元", AccountType.CURRENT, 10_000,
            currency = Currency.USD, initialRate = ExchangeRate.parse("31.00"),
        )

        assertEquals(account, service.get(account.id))
        assertEquals(Currency.USD, account.currency)
        assertEquals(10_000L, account.initialBalance)
        assertEquals(ExchangeRate.parse("31"), account.initialRate)
    }

    @Test
    fun aForeignAccountNeedsAnInitialRate() {
        assertEquals(
            DomainError.InitialRateRequired,
            errorOf { service.create("美元", AccountType.CURRENT, 0, currency = Currency.USD) },
        )
        assertEquals(emptyList(), service.list(includeArchived = true))
    }

    @Test
    fun aTwdAccountSavesNoRateEvenWhenOneIsGiven() {
        val account = service.create("錢包", AccountType.CASH, 0, initialRate = ExchangeRate.parse("31"))

        assertNull(account.initialRate)
        assertNull(service.get(account.id)!!.initialRate)
    }

    @Test
    fun theBalanceRangeFollowsTheCurrency() {
        val rate = ExchangeRate.parse("31")

        service.create("美元一", AccountType.CASH, 99_999_999_999, currency = Currency.USD, initialRate = rate)
        service.create("美元二", AccountType.CASH, -99_999_999_999, currency = Currency.USD, initialRate = rate)
        service.create("日圓", AccountType.CASH, 999_999_999, currency = Currency.JPY, initialRate = rate)

        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { service.create("美元三", AccountType.CASH, 100_000_000_000, currency = Currency.USD, initialRate = rate) },
        )
        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { service.create("日圓二", AccountType.CASH, 1_000_000_000, currency = Currency.JPY, initialRate = rate) },
        )
    }

    @Test
    fun theMinimumBalanceRangeFollowsTheCurrency() {
        val rate = ExchangeRate.parse("31")

        val ok = service.create(
            "美元", AccountType.CASH, 0, minimumBalance = 99_999_999_999, currency = Currency.USD, initialRate = rate,
        )

        assertEquals(99_999_999_999L, ok.minimumBalance)
        assertEquals(
            DomainError.MinimumBalanceOutOfRange,
            errorOf {
                service.create(
                    "美元二", AccountType.CASH, 0, minimumBalance = 100_000_000_000, currency = Currency.USD, initialRate = rate,
                )
            },
        )
        assertEquals(
            DomainError.MinimumBalanceOutOfRange,
            errorOf { service.create("台幣", AccountType.CASH, 0, minimumBalance = 1_000_000_000) },
        )
    }

    @Test
    fun updateKeepsTheCurrencyAndCanChangeTheInitialRate() {
        val account = service.create(
            "美元", AccountType.CURRENT, 10_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
        )

        val updated = service.update(account.id, "美元帳戶", 20_050, initialRate = ExchangeRate.parse("30.5"))

        assertEquals(Currency.USD, updated.currency)
        assertEquals(AccountType.CURRENT, updated.type)
        assertEquals(20_050L, updated.initialBalance)
        assertEquals(ExchangeRate.parse("30.50"), updated.initialRate)
        assertEquals(updated, service.get(account.id))
    }

    @Test
    fun updateOfAForeignAccountNeedsAnInitialRateAndKeepsTheStoredAccountOnFailure() {
        val account = service.create(
            "美元", AccountType.CURRENT, 10_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
        )

        assertEquals(DomainError.InitialRateRequired, errorOf { service.update(account.id, "美元", 10_000) })
        assertEquals(account, service.get(account.id))
    }

    @Test
    fun updateOfATwdAccountSavesNoRate() {
        val account = service.create("錢包", AccountType.CASH, 500)

        val updated = service.update(account.id, "錢包", 600, initialRate = ExchangeRate.parse("31"))

        assertNull(updated.initialRate)
    }

    @Test
    fun updateUsesTheRangeOfTheAccountCurrency() {
        val account = service.create(
            "美元", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
        )

        assertEquals(
            DomainError.AmountOutOfRange,
            errorOf { service.update(account.id, "美元", 100_000_000_000, initialRate = ExchangeRate.parse("31")) },
        )
        service.update(account.id, "美元", 99_999_999_999, initialRate = ExchangeRate.parse("31"))
    }

    @Test
    fun updateUsesTheMinimumBalanceRangeOfTheAccountCurrency() {
        val rate = ExchangeRate.parse("31")
        val account = service.create("美元", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = rate)

        val updated = service.update(account.id, "美元", 0, minimumBalance = 99_999_999_999, initialRate = rate)

        assertEquals(99_999_999_999L, updated.minimumBalance)
        assertEquals(
            DomainError.MinimumBalanceOutOfRange,
            errorOf { service.update(account.id, "美元", 0, minimumBalance = 100_000_000_000, initialRate = rate) },
        )
        assertEquals(updated, service.get(account.id))
    }
}
