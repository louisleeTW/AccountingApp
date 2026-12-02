package com.accountingapp.domain

import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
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

class MonthlyServiceTest {
    private val accountRepo = InMemoryAccountRepository()
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val monthly = MonthlyService(transactionRepo, categoryRepo, accountRepo, InMemoryStoreRepository())

    private val bank = accounts.create("活存", AccountType.CURRENT, 0)
    private val cash = accounts.create("現金", AccountType.CASH, 0)
    private val food = categories.add(CategoryType.EXPENSE, "餐飲")
    private val traffic = categories.add(CategoryType.EXPENSE, "交通")
    private val salary = categories.add(CategoryType.INCOME, "薪資")
    private val october = YearMonth(2026, 10)

    private fun expense(date: CalendarDate, amount: Long, categoryId: String = food.id) =
        transactions.add(TransactionDraft(TransactionType.EXPENSE, date, amount, accountId = bank.id, categoryId = categoryId))

    private fun addSpecExample() {
        expense(CalendarDate(2026, 10, 3), 120)
        expense(CalendarDate(2026, 10, 15), 80)
        expense(CalendarDate(2026, 10, 31), 50, traffic.id)
        transactions.add(TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 10, 25), 50_000, accountId = bank.id, categoryId = salary.id))
        transactions.add(TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 10, 20), 3_000, accountId = bank.id, toAccountId = cash.id))
        expense(CalendarDate(2026, 11, 1), 70)
    }

    @Test
    fun specExampleExpenseTotals() {
        addSpecExample()

        val totals = monthly.categoryTotals(october, CategoryType.EXPENSE)

        assertEquals(listOf("餐飲" to 200L, "交通" to 50L), totals.rows.map { it.category.name to it.amount })
        assertEquals(250, totals.total)
    }

    @Test
    fun specExampleIncomeTotalsLeaveOutTransfers() {
        addSpecExample()

        val totals = monthly.categoryTotals(october, CategoryType.INCOME)

        assertEquals(listOf("薪資" to 50_000L), totals.rows.map { it.category.name to it.amount })
        assertEquals(50_000, totals.total)
    }

    @Test
    fun monthlyListHasAllTypesOfTheMonthByDateThenNewestFirst() {
        addSpecExample()
        val sameDayLater = expense(CalendarDate(2026, 10, 3), 10)

        val list = monthly.transactionsIn(october)

        assertEquals(
            listOf(
                CalendarDate(2026, 10, 31) to 50L,
                CalendarDate(2026, 10, 25) to 50_000L,
                CalendarDate(2026, 10, 20) to 3_000L,
                CalendarDate(2026, 10, 15) to 80L,
                CalendarDate(2026, 10, 3) to 10L,
                CalendarDate(2026, 10, 3) to 120L,
            ),
            list.map { it.date to it.amount },
        )
        assertEquals(sameDayLater.id, list[4].id)
    }

    @Test
    fun monthWithoutRecordsIsEmpty() {
        addSpecExample()

        assertEquals(emptyList(), monthly.transactionsIn(YearMonth(2027, 1)))
        assertEquals(0, monthly.categoryTotals(YearMonth(2027, 1), CategoryType.EXPENSE).total)
        assertEquals(emptyList(), monthly.categoryTotals(YearMonth(2027, 1), CategoryType.EXPENSE).rows)
    }

    @Test
    fun disabledCategoryStillShowsAndEqualAmountsSortByName() {
        val drinks = categories.add(CategoryType.EXPENSE, "Bdrinks")
        val apps = categories.add(CategoryType.EXPENSE, "Apps")
        expense(CalendarDate(2026, 10, 1), 100, drinks.id)
        expense(CalendarDate(2026, 10, 2), 100, apps.id)
        expense(CalendarDate(2026, 10, 3), 300, food.id)
        categories.disable(food.id)

        val totals = monthly.categoryTotals(october, CategoryType.EXPENSE)

        assertEquals(listOf("餐飲", "Apps", "Bdrinks"), totals.rows.map { it.category.name })
        assertEquals(500, totals.total)
    }

    @Test
    fun recordsOfArchivedAccountStillShowInTheMonth() {
        expense(CalendarDate(2026, 10, 5), 40)
        accounts.archive(bank.id)

        assertEquals(1, monthly.transactionsIn(october).size)
    }
}
