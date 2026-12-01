package com.accountingapp.data

import com.accountingapp.data.db.AccountingDatabase
import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.budget.BudgetService
import com.accountingapp.domain.card.CardPaymentService
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.monthly.MonthlyChartsService
import com.accountingapp.domain.monthly.MonthlyService
import com.accountingapp.domain.points.PointsService
import com.accountingapp.domain.reconciliation.ReconciliationService
import com.accountingapp.domain.reconciliation.ReconciliationStatusTracker
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.systemToday
import com.accountingapp.domain.transaction.TransactionService

/**
 * The domain services of the app, all stored in one SQLDelight database.
 * [today] gives the date for the actions that skip recurring due dates, such as restoring an account.
 */
class AccountingServices(database: AccountingDatabase, today: () -> CalendarDate = ::systemToday) {
    private val accountRepository = SqlDelightAccountRepository(database)
    private val categoryRepository = SqlDelightCategoryRepository(database)
    private val transactionRepository = SqlDelightTransactionRepository(database)
    private val budgetRepository = SqlDelightBudgetRepository(database)
    private val recurringRepository = SqlDelightRecurringRuleRepository(database)
    private val storeRepository = SqlDelightStoreRepository(database)
    private val pointsRecordRepository = SqlDelightPointsRecordRepository(database)
    private val cardRepository = SqlDelightCardRepository(database)
    private val cardPaymentRepository = SqlDelightCardPaymentRepository(database)

    private val reconciliationRepository = SqlDelightReconciliationRepository(database)

    private val atomicWrite = SqlDelightAtomicWrite(database)

    /** Sets a reconciled month back to not reconciled when a record or a payment of it is added, changed, deleted, or generated. */
    private val reconciliationReset = ReconciliationStatusTracker(reconciliationRepository, accountRepository)

    val transactions = TransactionService(
        transactionRepository, accountRepository, categoryRepository, stores = storeRepository, cards = cardRepository,
        payments = cardPaymentRepository,
        pointsRecords = pointsRecordRepository, atomic = atomicWrite, reconciliation = reconciliationReset,
    )
    val recurring = RecurringService(
        recurringRepository, transactions, accountRepository, categoryRepository, cards = cardRepository, atomic = atomicWrite,
    )
    val accounts = AccountService(
        accountRepository,
        beforeUnarchive = { recurring.onAccountRestored(it, today()) },
        pointsRecords = pointsRecordRepository,
        cards = cardRepository,
    )
    val cards = CardService(cardRepository, accountRepository, beforeUnarchive = { recurring.onCardRestored(it, today()) })
    val cardPayments = CardPaymentService(
        cardPaymentRepository, cardRepository, accountRepository, records = transactionRepository, reconciliation = reconciliationReset,
        atomic = atomicWrite,
    )
    val cardUnpaid = CardUnpaidService(cardRepository, transactionRepository, cardPaymentRepository)
    val categories = CategoryService(categoryRepository, beforeEnable = { recurring.onCategoryEnabled(it, today()) })
    val balances = BalanceService(accountRepository, transactionRepository, pointsRecordRepository, cardPaymentRepository)
    val points = PointsService(pointsRecordRepository, accountRepository)
    val monthly = MonthlyService(
        transactionRepository, categoryRepository, accountRepository, storeRepository, cards = cardRepository, payments = cardPaymentRepository,
    )
    val monthlyCharts = MonthlyChartsService(
        transactionRepository, categoryRepository, accountRepository, cards = cardRepository, payments = cardPaymentRepository,
        pointsRecords = pointsRecordRepository,
    )
    val budgets = BudgetService(budgetRepository, accounts, categories, transactionRepository)
    val stores = StoreService(storeRepository, transactionRepository)
    val reconciliation = ReconciliationService(
        reconciliationRepository, accountRepository, cardRepository, categoryRepository, transactionRepository, cardPaymentRepository,
        pointsRecordRepository, transactions, atomic = atomicWrite,
    )

    /** The work of the first open of the process: the initial categories, then the fixed categories. */
    fun prepareOnFirstOpen() {
        categories.seedDefaultsIfEmpty()
        categories.ensureFixedCategories()
    }
}
