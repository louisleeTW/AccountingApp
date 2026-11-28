package com.accountingapp.domain.recurring

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.time.Clock

/** A record store that can be told to fail every save, to test that a run saves all records or none. */
class FlakyTransactionRepository(private val delegate: TransactionRepository) : TransactionRepository by delegate {
    var failOnSave = false
    var saveCount = 0
    var onSave: () -> Unit = {}

    /** Fails the save of a record that this test accepts, for example the record of one rule. */
    var failWhen: (Transaction) -> Boolean = { false }

    override fun save(transaction: Transaction) {
        saveCount++
        onSave()
        if (failOnSave || failWhen(transaction)) throw IllegalStateException("write failed")
        delegate.save(transaction)
    }
}

/**
 * The services of the recurring feature on in-memory storage, with a settable "today". The card, points and payment storage,
 * and the clock of the record service, can be given, for a test world that uses cards (`CardRuleWorld`).
 */
open class RecurringFixture(clock: () -> Long = { Clock.System.now().toEpochMilliseconds() }) {
    var today = CalendarDate(2027, 2, 20)

    val accountRepo = InMemoryAccountRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val cardRepo = InMemoryCardRepository()
    val pointsRepo = InMemoryPointsRecordRepository()
    val paymentRepo = InMemoryCardPaymentRepository()
    val transactionRepo = FlakyTransactionRepository(InMemoryTransactionRepository())
    val ruleRepo = InMemoryRecurringRuleRepository(transactionRepo)
    val transactions = TransactionService(
        transactionRepo, accountRepo, categoryRepo, clock = clock, stores = InMemoryStoreRepository(), cards = cardRepo,
        payments = paymentRepo, pointsRecords = pointsRepo,
    )
    val balances = BalanceService(accountRepo, transactionRepo, pointsRepo, paymentRepo)
    val recurring = RecurringService(ruleRepo, transactions, accountRepo, categoryRepo, cards = cardRepo)
    val accounts = AccountService(accountRepo, pointsRepo, cardRepo, beforeUnarchive = { recurring.onAccountRestored(it, today) })
    val cards = CardService(cardRepo, accountRepo, beforeUnarchive = { recurring.onCardRestored(it, today) })
    val categories = CategoryService(categoryRepo, beforeEnable = { recurring.onCategoryEnabled(it, today) })

    val bank = accounts.create("活存", AccountType.CURRENT, 10_000)
    val cash = accounts.create("現金", AccountType.CASH, 2_000)
    val food = categories.add(CategoryType.EXPENSE, "餐飲")
    val salary = categories.add(CategoryType.INCOME, "薪資")

    fun expense(period: RecurringPeriod, start: CalendarDate, amount: Long = 100, note: String = "") =
        RecurringRuleDraft(TransactionType.EXPENSE, amount, bank.id, null, food.id, period, start, note)

    fun income(period: RecurringPeriod, start: CalendarDate, amount: Long = 50_000, note: String = "") =
        RecurringRuleDraft(TransactionType.INCOME, amount, bank.id, null, salary.id, period, start, note)

    fun transfer(period: RecurringPeriod, start: CalendarDate, amount: Long = 1_000, note: String = "") =
        RecurringRuleDraft(TransactionType.TRANSFER, amount, bank.id, cash.id, null, period, start, note)

    fun balanceOf(accountId: String): Long = balances.balanceOf(accountId)

    /** The warning state of an account: it has a lower limit and its balance is below it. */
    fun isBelowMinimumBalance(accountId: String): Boolean {
        val limit = accountRepo.get(accountId)!!.minimumBalance ?: return false
        return balanceOf(accountId) < limit
    }

    fun records(): List<Transaction> =
        transactionRepo.getAll().sortedWith(compareBy<Transaction> { it.date }.thenBy { it.createdOrder })

    fun recordDates(): List<CalendarDate> = records().map { it.date }
}

fun date(year: Int, month: Int, day: Int) = CalendarDate(year, month, day)
