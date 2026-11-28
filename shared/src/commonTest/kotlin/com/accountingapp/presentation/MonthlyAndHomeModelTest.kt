package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MonthlyAndHomeModelTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val monthly = MonthlyViewModel(MonthlyService(transactionRepo, categoryRepo, accountRepo, InMemoryStoreRepository()))
    private val home = HomeModel(AccountListModel(accounts, BalanceService(accountRepo, transactionRepo, InMemoryPointsRecordRepository())))

    private val wallet = accounts.create("錢包", AccountType.CASH, 1_000)
    private val bank = accounts.create("銀行", AccountType.CURRENT, 0)
    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val traffic = categories.add(CategoryType.EXPENSE, "交通")
    private val salary = categories.add(CategoryType.INCOME, "薪資")

    private fun add(type: TransactionType, y: Int, m: Int, d: Int, amount: Long, cat: String?, to: String? = null, note: String = "") =
        transactions.add(TransactionDraft(type, CalendarDate(y, m, d), amount, wallet.id, to, cat, note))

    private fun specExample() {
        add(TransactionType.EXPENSE, 2026, 10, 3, 120, food.id)
        add(TransactionType.EXPENSE, 2026, 10, 15, 80, food.id, note = "午餐")
        add(TransactionType.EXPENSE, 2026, 10, 31, 50, traffic.id)
        add(TransactionType.INCOME, 2026, 10, 25, 50_000, salary.id)
        add(TransactionType.TRANSFER, 2026, 10, 20, 3_000, null, to = bank.id)
        add(TransactionType.EXPENSE, 2026, 11, 1, 70, food.id)
    }

    @Test
    fun categoryTablesFollowTheSpecExample() {
        specExample()

        val state = monthly.load(YearMonth(2026, 10))

        assertEquals("2026/10", state.monthText)
        assertEquals(listOf("餐飲" to "200", "交通" to "50", "合計" to "250"), state.expense.map { it.label to it.amountText })
        assertEquals(listOf("薪資" to "50,000", "合計" to "50,000"), state.income.map { it.label to it.amountText })
        assertEquals(false, state.isEmpty)
    }

    @Test
    fun recordRowsAreSortedAndShownPerTheSpec() {
        specExample()

        val rows = monthly.load(YearMonth(2026, 10)).records

        assertEquals(listOf("2026/10/31", "2026/10/25", "2026/10/20", "2026/10/15", "2026/10/03"), rows.map { it.dateText })
        val transfer = rows[2]
        assertEquals("轉帳", transfer.typeLabel)
        assertEquals("-", transfer.categoryText)
        assertEquals("錢包 → 銀行", transfer.accountText)
        assertEquals("NT$ 3,000", transfer.amountText)
        assertEquals("-", transfer.noteText)
        assertEquals("午餐", rows[3].noteText)
        assertEquals("餐飲", rows[3].categoryText)
        assertEquals("錢包", rows[3].accountText)
    }

    @Test
    fun recordRowsCarryTheTransactionTypeSoTheScreenCanColorTheAmount() {
        specExample()

        val rows = monthly.load(YearMonth(2026, 10)).records

        assertEquals(
            listOf(TransactionType.EXPENSE, TransactionType.INCOME, TransactionType.TRANSFER, TransactionType.EXPENSE, TransactionType.EXPENSE),
            rows.map { it.type },
        )
    }

    @Test
    fun emptyMonthIsEmptyAndMonthNavigationCrossesYears() {
        val state = monthly.load(YearMonth(2027, 1))

        assertTrue(state.isEmpty)
        assertTrue(state.expense.isEmpty() && state.income.isEmpty() && state.records.isEmpty())
        assertEquals(YearMonth(2026, 12), monthly.previous(YearMonth(2027, 1)))
        assertEquals(YearMonth(2027, 1), monthly.next(YearMonth(2026, 12)))
        assertEquals("2026/01", monthly.load(YearMonth(2026, 1)).monthText)
    }

    @Test
    fun homeShowsTotalAndActiveAccountsOnly() {
        add(TransactionType.EXPENSE, 2026, 10, 3, 200, food.id)
        accounts.archive(bank.id)

        val state = home.load()

        assertEquals("NT$ 800", state.totalText)
        assertEquals(listOf("錢包"), state.accounts.map { it.name })
        assertEquals("NT$ 800", state.accounts.single().balanceText)
        assertEquals("隨身現金", state.accounts.single().typeLabel)
        assertEquals(false, state.isEmpty)
    }

    @Test
    fun homeWithoutAccountsIsEmptyWithZeroTotal() {
        accountRepo.getAll().forEach { accounts.archive(it.id) }

        val state = home.load()

        assertTrue(state.isEmpty)
        assertEquals("NT$ 0", state.totalText)
    }
}
