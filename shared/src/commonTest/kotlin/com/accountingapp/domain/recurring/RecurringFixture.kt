package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType

/** A record store that can be told to fail every save, to test that a run saves all records or none. */
class FlakyTransactionRepository(private val delegate: TransactionRepository) : TransactionRepository by delegate {
    var failOnSave = false
    var saveCount = 0
    var onSave: () -> Unit = {}

    override fun save(transaction: Transaction) {
        saveCount++
        onSave()
        if (failOnSave) throw IllegalStateException("write failed")
        delegate.save(transaction)
    }
}

/** The services of the recurring feature on in-memory storage, with a settable "today". */
class RecurringFixture {
    var today = CalendarDate(2027, 2, 20)

    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val transactionRepo = FlakyTransactionRepository(InMemoryTransactionRepository())
    val ruleRepo = InMemoryRecurringRuleRepository(transactionRepo)
    val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo)
    val recurring = RecurringService(ruleRepo, transactions, accountRepo, categoryRepo)
    val accounts = AccountService(accountRepo, beforeUnarchive = { recurring.onAccountRestored(it, today) })
    val categories = CategoryService(categoryRepo, beforeEnable = { recurring.onCategoryEnabled(it, today) })

    val bank = accounts.create("活存", AccountType.CURRENT, 10_000)
    val cash = accounts.create("現金", AccountType.CASH, 2_000)
    val food = categories.add(CategoryType.EXPENSE, "餐飲")
    val salary = categories.add(CategoryType.INCOME, "薪資")

    fun expense(period: RecurringPeriod, start: CalendarDate, amount: Long = 100, note: String = "") =
        RecurringRuleDraft(TransactionType.EXPENSE, amount, bank.id, null, food.id, period, start, note)

    fun income(period: RecurringPeriod, start: CalendarDate, amount: Long = 50_000) =
        RecurringRuleDraft(TransactionType.INCOME, amount, bank.id, null, salary.id, period, start, "")

    fun transfer(period: RecurringPeriod, start: CalendarDate, amount: Long = 1_000) =
        RecurringRuleDraft(TransactionType.TRANSFER, amount, bank.id, cash.id, null, period, start, "")

    fun records(): List<Transaction> =
        transactionRepo.getAll().sortedWith(compareBy<Transaction> { it.date }.thenBy { it.createdOrder })

    fun recordDates(): List<CalendarDate> = records().map { it.date }
}

fun date(year: Int, month: Int, day: Int) = CalendarDate(year, month, day)
