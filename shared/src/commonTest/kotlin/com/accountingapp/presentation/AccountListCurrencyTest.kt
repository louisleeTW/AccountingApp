package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The account list rows of foreign accounts: the balance in the account currency, the TWD value, the warning, the total. */
class AccountListCurrencyTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, clock = { 1L }, stores = InMemoryStoreRepository())
    private val model = AccountListModel(accounts, BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository()))
    private val food = categories.add(CategoryType.EXPENSE, "餐飲")

    private fun foreign(name: String, currency: Currency, balance: Long, rate: String, minimum: Long? = null): Account =
        accounts.create(name, AccountType.CURRENT, balance, minimumBalance = minimum, currency = currency, initialRate = ExchangeRate.parse(rate))

    private fun row(name: String, showArchived: Boolean = false) = model.load(showArchived).rows.first { it.name == name }

    @Test
    fun aNegativeUsdAccountShowsItsBalanceInUsdAndItsTwdValueOnASecondLine() {
        foreign("美元", Currency.USD, -120_000, "32.00")

        val usd = row("美元")

        assertEquals("-USD 1,200.00", usd.balanceText)
        assertEquals("約 -NT$ 38,400", usd.twdValueText)
    }

    @Test
    fun aPositiveForeignAccountShowsApproximatelyWithoutASign() {
        foreign("美元", Currency.USD, 10_000, "31.00")

        assertEquals("USD 100.00", row("美元").balanceText)
        assertEquals("約 NT$ 3,100", row("美元").twdValueText)
    }

    @Test
    fun anIntegerForeignCurrencyShowsNoDecimalsAndRoundsTheValue() {
        foreign("日圓", Currency.JPY, 12_000, "0.2150")
        foreign("韓元", Currency.KRW, -2_500, "0.2150")

        assertEquals("JPY 12,000", row("日圓").balanceText)
        assertEquals("約 NT$ 2,580", row("日圓").twdValueText)
        assertEquals("-KRW 2,500", row("韓元").balanceText)
        assertEquals("約 -NT$ 538", row("韓元").twdValueText)
    }

    @Test
    fun aValueThatRoundsToZeroIsShownWithoutASign() {
        foreign("日圓", Currency.JPY, -2, "0.2")

        assertEquals("約 NT$ 0", row("日圓").twdValueText)
    }

    @Test
    fun aTwdAccountShowsItsBalanceAndNoSecondLine() {
        accounts.create("活存", AccountType.CURRENT, -1_200)

        val twd = row("活存")

        assertEquals("-NT$ 1,200", twd.balanceText)
        assertNull(twd.twdValueText)
    }

    @Test
    fun theSecondLineUsesTheLatestRateOfTheRecordsOfTheAccount() {
        val usd = foreign("美元", Currency.USD, 10_000, "31.00")
        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 11, 10), 2_000, usd.id, categoryId = food.id,
                rate = ExchangeRate.parse("31.50"),
            ),
        )

        assertEquals("USD 80.00", row("美元").balanceText)
        assertEquals("約 NT$ 2,520", row("美元").twdValueText)
    }

    @Test
    fun theTotalAddsTwdBalancesAndTheTwdValuesOfTheShownForeignAccounts() {
        accounts.create("活存", AccountType.CURRENT, 10_000)
        foreign("美元", Currency.USD, 10_000, "31.00")
        val hidden = foreign("歐元", Currency.EUR, 10_000, "35.00")
        accounts.archive(hidden.id)

        assertEquals("NT$ 13,100", model.load(showArchived = false).totalText)
        assertEquals("NT$ 13,100", model.load(showArchived = true).totalText)
    }

    @Test
    fun anArchivedForeignAccountIsListedWithItsValueButNotCountedInTheTotal() {
        val usd = foreign("美元", Currency.USD, 10_000, "31.00")
        accounts.archive(usd.id)

        val state = model.load(showArchived = true)

        assertEquals("約 NT$ 3,100", state.rows.single().twdValueText)
        assertEquals("NT$ 0", state.totalText)
    }

    @Test
    fun aListWithANegativeForeignValueShowsANegativeTotal() {
        accounts.create("現金", AccountType.CASH, 1_200)
        val trip = foreign("美元", Currency.USD, 10_000, "31.00")
        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 11, 10), 130_000, trip.id, categoryId = food.id,
                rate = ExchangeRate.parse("32.00"),
            ),
        )

        val state = model.load(showArchived = false)

        assertEquals("-USD 1,200.00", row("美元").balanceText)
        assertEquals("約 -NT$ 38,400", row("美元").twdValueText)
        assertEquals("NT$ 1,200", row("現金").balanceText)
        assertNull(row("現金").twdValueText)
        assertEquals("-NT$ 37,200", state.totalText)
    }

    @Test
    fun aMixedListTotalAddsTheRoundedValueOfEachRowAndOnlyTheLowRowIsWarned() {
        accounts.create("台幣主帳", AccountType.CURRENT, 10_000)
        val twdNegative = accounts.create("台幣負", AccountType.CURRENT, 0)
        transactions.add(TransactionDraft(TransactionType.EXPENSE, CalendarDate(2026, 11, 10), 1_200, twdNegative.id, categoryId = food.id))
        foreign("美元正", Currency.USD, 123_456, "31.00")
        foreign("日圓正", Currency.JPY, 12_000, "0.2150")
        val jpyNegative = foreign("日圓負", Currency.JPY, 0, "0.2150")
        transactions.add(
            TransactionDraft(
                TransactionType.EXPENSE, CalendarDate(2026, 11, 10), 2_500, jpyNegative.id, categoryId = food.id,
                rate = ExchangeRate.parse("0.2150"),
            ),
        )
        foreign("美元零", Currency.USD, 0, "31.00")
        foreign("美元低", Currency.USD, 999, "32.00", minimum = 1_000)
        foreign("美元足", Currency.USD, 1_000, "32.00", minimum = 1_000)

        val state = model.load(showArchived = false)

        assertEquals("-NT$ 1,200", row("台幣負").balanceText)
        assertNull(row("台幣負").twdValueText)
        assertEquals("USD 1,234.56", row("美元正").balanceText)
        assertEquals("約 NT$ 38,271", row("美元正").twdValueText)
        assertEquals("JPY 12,000", row("日圓正").balanceText)
        assertEquals("約 NT$ 2,580", row("日圓正").twdValueText)
        assertEquals("-JPY 2,500", row("日圓負").balanceText)
        assertEquals("約 -NT$ 538", row("日圓負").twdValueText)
        assertEquals("USD 0.00", row("美元零").balanceText)
        assertEquals("約 NT$ 0", row("美元零").twdValueText)
        assertEquals("約 NT$ 320", row("美元低").twdValueText)
        assertEquals(listOf("美元低"), state.rows.filter { it.belowMinimum }.map { it.name })
        assertEquals("餘額低於存款下限", row("美元低").warningHint)
        assertNull(row("美元足").warningHint)
        assertEquals("NT$ 49,753", state.totalText)
    }

    @Test
    fun theWarningComparesTheBalanceWithTheMinimumInTheAccountCurrency() {
        foreign("美元低", Currency.USD, 999, "32.00", minimum = 1_000)
        foreign("美元等", Currency.USD, 1_000, "32.00", minimum = 1_000)
        foreign("日圓低", Currency.JPY, 99, "0.2", minimum = 100)

        assertTrue(row("美元低").belowMinimum)
        assertFalse(row("美元等").belowMinimum)
        assertTrue(row("日圓低").belowMinimum)
    }

    @Test
    fun aTwdValueOutOfRangeFailsTheLoadWithADefinedErrorInsteadOfAWrappedValue() {
        // The services refuse a rate above 9,999.999999; a stored one is read as it is.
        val usd = foreign("美元", Currency.USD, 99_999_999_999, "1")
        accountRepo.save(usd.copy(initialRate = ExchangeRate.ofMicros(9_000_000_000_000_000_000L)))

        val error = assertFailsWith<DomainException> { model.load(showArchived = false) }

        assertEquals(DomainError.TwdValueOutOfRange, error.error)
    }
}
