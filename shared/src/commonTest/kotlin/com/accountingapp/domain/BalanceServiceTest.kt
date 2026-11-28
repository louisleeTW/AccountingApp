package com.accountingapp.domain

import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals

class BalanceServiceTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val balances = BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())

    private val bank = accounts.create("活存", AccountType.CURRENT, 10_000)
    private val cash = accounts.create("現金", AccountType.CASH, 2_000)
    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val salary = categories.add(CategoryType.INCOME, "薪資")
    private val day = CalendarDate(2026, 10, 3)

    private fun balances() = Triple(balances.balanceOf(bank.id), balances.balanceOf(cash.id), balances.totalAssets())

    @Test
    fun specCalculationExampleStepByStep() {
        assertEquals(Triple(10_000L, 2_000L, 12_000L), balances())

        val expense = transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 500, accountId = bank.id, categoryId = food.id))
        assertEquals(Triple(9_500L, 2_000L, 11_500L), balances())

        transactions.add(TransactionDraft(TransactionType.TRANSFER, day, 1_000, accountId = bank.id, toAccountId = cash.id))
        assertEquals(Triple(8_500L, 3_000L, 11_500L), balances())

        transactions.edit(expense.id, TransactionDraft(TransactionType.EXPENSE, day, 300, accountId = bank.id, categoryId = food.id))
        assertEquals(Triple(8_700L, 3_000L, 11_700L), balances())

        transactions.delete(expense.id)
        assertEquals(Triple(9_000L, 3_000L, 12_000L), balances())
    }

    @Test
    fun incomeAddsToBalanceAndFutureDatedRecordsCount() {
        transactions.add(TransactionDraft(TransactionType.INCOME, CalendarDate(2099, 1, 1), 50_000, accountId = bank.id, categoryId = salary.id))
        transactions.add(TransactionDraft(TransactionType.EXPENSE, CalendarDate(2099, 2, 1), 100, accountId = bank.id, categoryId = food.id))

        assertEquals(59_900, balances.balanceOf(bank.id))
    }

    @Test
    fun balanceCanBeNegativeAndHasNoUpperLimit() {
        transactions.add(TransactionDraft(TransactionType.EXPENSE, day, 999_999_999, accountId = cash.id, categoryId = food.id))
        transactions.add(TransactionDraft(TransactionType.INCOME, day, 999_999_999, accountId = bank.id, categoryId = salary.id))
        transactions.add(TransactionDraft(TransactionType.INCOME, day, 999_999_999, accountId = bank.id, categoryId = salary.id))

        assertEquals(2_000 - 999_999_999L, balances.balanceOf(cash.id))
        assertEquals(10_000 + 2 * 999_999_999L, balances.balanceOf(bank.id))
    }

    @Test
    fun archivedAccountIsLeftOutOfOverviewAndTotalUntilRestored() {
        accounts.archive(cash.id)

        val overview = balances.overview()

        assertEquals(listOf("活存"), overview.accounts.map { it.account.name })
        assertEquals(10_000, overview.totalAssets)
        accounts.unarchive(cash.id)
        assertEquals(12_000, balances.totalAssets())
    }

    @Test
    fun overviewListsAccountsByNameWithBalances() {
        accounts.create("A帳戶", AccountType.FIXED_DEPOSIT, 300)

        val overview = balances.overview()

        assertEquals(listOf("A帳戶" to 300L, "活存" to 10_000L, "現金" to 2_000L), overview.accounts.map { it.account.name to it.balance })
        assertEquals(12_300, overview.totalAssets)
    }

    @Test
    fun totalAssetsIsZeroWithoutAccounts() {
        val empty = BalanceService(InMemoryAccountRepository(), InMemoryTransactionRepository(), InMemoryPointsRecordRepository())

        assertEquals(0, empty.totalAssets())
        assertEquals(emptyList(), empty.overview().accounts)
    }
}
