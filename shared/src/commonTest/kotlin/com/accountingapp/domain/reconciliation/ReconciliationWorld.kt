package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardPaymentService
import com.accountingapp.domain.card.CardService
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.card.InMemoryCardPaymentRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.points.PointsService
import com.accountingapp.domain.recurring.InMemoryRecurringRuleRepository
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.AtomicWrite
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType

/** A status store that can be told to fail every save, to test that a write of the status fails as a whole. */
class FlakyReconciliationRepository(private val delegate: ReconciliationRepository) : ReconciliationRepository by delegate {
    var failOnSave = false

    override fun save(entry: ReconciliationEntry) {
        if (failOnSave) throw IllegalStateException("write failed")
        delegate.save(entry)
    }
}

/** A record store that can be told to fail the next save once, to test that a failed write of the record itself leaves no trace. */
class FailOnceTransactionRepository(private val delegate: TransactionRepository) : TransactionRepository by delegate {
    var failNextSave = false

    override fun save(transaction: Transaction) {
        if (failNextSave) {
            failNextSave = false
            throw IllegalStateException("write failed")
        }
        delegate.save(transaction)
    }
}

/**
 * The unit of writes of the in-memory storage: when [block] throws, the records, the payments, and the statuses go back to what
 * they were before it, as the database transaction of the storage does. A status that [block] added and did not exist before
 * cannot be removed here; the tests that use it write the status of an object that has one.
 */
class RollbackAtomicWrite(
    private val records: TransactionRepository,
    private val payments: CardPaymentRepository,
    private val entries: ReconciliationRepository,
) : AtomicWrite {
    override fun <T> run(block: () -> T): T {
        val recordsBefore = records.getAllWithItems()
        val paymentsBefore = payments.getAll()
        val entriesBefore = entries.getAll()
        try {
            return block()
        } catch (e: Throwable) {
            records.getAll().filter { now -> recordsBefore.none { it.id == now.id } }.forEach { records.delete(it.id) }
            recordsBefore.forEach(records::save)
            payments.getAll().filter { now -> paymentsBefore.none { it.id == now.id } }.forEach { payments.delete(it.id) }
            paymentsBefore.forEach(payments::save)
            entriesBefore.forEach(entries::save)
            throw e
        }
    }
}

fun month(year: Int, month: Int) = YearMonth(year, month)

fun day(year: Int, month: Int, day: Int) = CalendarDate(year, month, day)

/**
 * The services of the reconciliation on in-memory storage. "Today" is [today], 2026/11/05 as in the example of the specification.
 * The fixed categories exist (the app adds them at its first open); [withFixedCategories] false leaves them out.
 */
class ReconciliationWorld(var today: CalendarDate = day(2026, 11, 5), withFixedCategories: Boolean = true) {
    val accountRepo = InMemoryAccountRepository()
    val cardRepo = InMemoryCardRepository()
    val paymentRepo = InMemoryCardPaymentRepository()
    val categoryRepo = InMemoryCategoryRepository()
    val transactionRepo = InMemoryTransactionRepository()

    /** The record store that the record service writes to: the same records as [transactionRepo], with a save that can fail once. */
    val flakyTransactions = FailOnceTransactionRepository(transactionRepo)
    val pointsRepo = InMemoryPointsRecordRepository()
    val storeRepo = InMemoryStoreRepository()
    val entryStore = InMemoryReconciliationRepository()
    val entryRepo = FlakyReconciliationRepository(entryStore)
    val tracker = ReconciliationStatusTracker(entryRepo, accountRepo)
    private val atomic = RollbackAtomicWrite(transactionRepo, paymentRepo, entryStore)

    val accounts = AccountService(accountRepo, pointsRepo, cardRepo)
    val cards = CardService(cardRepo, accountRepo)
    val categories = CategoryService(categoryRepo)
    val transactions = TransactionService(
        flakyTransactions, accountRepo, categoryRepo, clock = { 5_000L }, stores = storeRepo, cards = cardRepo, payments = paymentRepo,
        pointsRecords = pointsRepo, atomic = atomic, reconciliation = tracker,
    )
    val payments = CardPaymentService(
        paymentRepo, cardRepo, accountRepo, clock = { 5_000L }, records = transactionRepo, reconciliation = tracker, atomic = atomic,
    )
    val pointsService = PointsService(pointsRepo, accountRepo)
    val balances = BalanceService(accountRepo, transactionRepo, pointsRepo, paymentRepo)
    val unpaid = CardUnpaidService(cardRepo, transactionRepo, paymentRepo)
    val ruleRepo = InMemoryRecurringRuleRepository(transactionRepo)
    val recurring = RecurringService(ruleRepo, transactions, accountRepo, categoryRepo, cards = cardRepo, atomic = atomic)
    val reconciliation = ReconciliationService(
        repository = entryRepo, accounts = accountRepo, cards = cardRepo, categories = categoryRepo, transactionRecords = transactionRepo,
        payments = paymentRepo, pointsRecords = pointsRepo, transactions = transactions, atomic = atomic,
    )

    init {
        if (withFixedCategories) categories.ensureFixedCategories()
    }

    val food: Category = categories.add(CategoryType.EXPENSE, "餐飲")
    val salary: Category = categories.add(CategoryType.INCOME, "薪資")

    // ---- objects ----

    fun current(name: String = "活存", balance: Long = 10_000): Account = accounts.create(name, AccountType.CURRENT, balance)

    fun cash(name: String = "現金", balance: Long = 0): Account = accounts.create(name, AccountType.CASH, balance)

    fun usd(name: String = "美元", balance: Long = 0, rate: String = "31.5"): Account =
        accounts.create(name, AccountType.CURRENT, balance, currency = Currency.USD, initialRate = ExchangeRate.parse(rate))

    fun points(name: String = "點數"): Account = accounts.create(name, AccountType.POINTS, 0, pointsUnit = "點", initialPoints = 0)

    fun card(
        bound: Account,
        name: String = "卡A",
        closingDay: Int? = null,
        initialUnpaid: Long = 0,
        rewardRate: String? = null,
        rewardAccount: Account? = null,
    ): Card = cards.create(
        CardDraft(
            name, bound.id, closingDay = closingDay, initialUnpaid = initialUnpaid,
            rewardRate = rewardRate?.let(RewardRate::parse), rewardAccountId = rewardAccount?.id,
        ),
    )

    fun archive(account: Account) {
        accounts.archive(account.id)
    }

    fun restore(account: Account) {
        accounts.unarchive(account.id)
    }

    /** Archives the account straight in the repository, so a test can archive an account that a card still uses. */
    fun forceArchive(account: Account) {
        accountRepo.save(accountRepo.get(account.id)!!.copy(archived = true))
    }

    fun archive(card: Card) {
        cards.archive(card.id)
    }

    fun restore(card: Card) {
        cards.unarchive(card.id)
    }

    fun target(account: Account): ReconciliationTarget = ReconciliationTarget.OfAccount(account.id)

    fun target(card: Card): ReconciliationTarget = ReconciliationTarget.OfCard(card.id)

    // ---- records ----

    fun income(account: Account, amount: Long, date: CalendarDate): Transaction =
        transactions.add(TransactionDraft(TransactionType.INCOME, date, amount, account.id, categoryId = salary.id))

    fun expense(account: Account, amount: Long, date: CalendarDate): Transaction =
        transactions.add(TransactionDraft(TransactionType.EXPENSE, date, amount, account.id, categoryId = food.id))

    fun transfer(from: Account, to: Account, amount: Long, date: CalendarDate, fee: Long = 0): Transaction =
        transactions.add(TransactionDraft(TransactionType.TRANSFER, date, amount, from.id, toAccountId = to.id, fee = fee))

    fun cardExpenseDraft(card: Card, amount: Long, date: CalendarDate) =
        TransactionDraft(TransactionType.EXPENSE, date, amount, card.boundAccountId, categoryId = food.id, cardId = card.id)

    fun cardExpense(card: Card, amount: Long, date: CalendarDate): Transaction = transactions.add(cardExpenseDraft(card, amount, date))

    fun cardRefund(card: Card, amount: Long, date: CalendarDate): Transaction =
        transactions.add(TransactionDraft(TransactionType.INCOME, date, amount, card.boundAccountId, categoryId = salary.id, cardId = card.id))

    fun pay(card: Card, amount: Long, date: CalendarDate, from: Account): CardPayment =
        payments.add(card.id, CardPaymentDraft(amount, date, from.id))

    /** The record of the draft of [transaction] with another amount, date, and account (an edit of the record). */
    fun draftOf(transaction: Transaction): TransactionDraft = TransactionDraft(
        transaction.type, transaction.date, transaction.amount, transaction.accountId, transaction.toAccountId, transaction.categoryId,
        transaction.note, cardId = transaction.cardId, consumptionCurrency = transaction.consumptionCurrency, fee = transaction.fee,
    )

    // ---- the reconciliation ----

    fun rows(month: YearMonth) = reconciliation.rows(month)

    fun rowOf(target: ReconciliationTarget, month: YearMonth) = reconciliation.rowOf(target, month)

    fun rowOf(account: Account, month: YearMonth) = reconciliation.rowOf(target(account), month)

    fun rowOf(card: Card, month: YearMonth) = reconciliation.rowOf(target(card), month)

    fun saveActual(target: ReconciliationTarget, month: YearMonth, actual: Long) = reconciliation.saveActual(target, month, actual, today)

    fun saveActual(account: Account, month: YearMonth, actual: Long) = saveActual(target(account), month, actual)

    fun saveActual(card: Card, month: YearMonth, actual: Long) = saveActual(target(card), month, actual)

    fun adjust(target: ReconciliationTarget, month: YearMonth, expectedDifference: Long) =
        reconciliation.createAdjustment(target, month, expectedDifference, today)

    fun cancel(target: ReconciliationTarget, month: YearMonth) = reconciliation.cancel(target, month)

    /** Saves the actual amount that equals the book amount of the month, so that the object is 已對帳 today. */
    fun reconcile(account: Account, month: YearMonth) {
        saveActual(account, month, rowOf(account, month).bookAmount)
    }

    fun reconcile(card: Card, month: YearMonth) {
        saveActual(card, month, rowOf(card, month).bookAmount)
    }

    fun status(account: Account, month: YearMonth): ReconciliationStatus = rowOf(account, month).status

    fun status(card: Card, month: YearMonth): ReconciliationStatus = rowOf(card, month).status

    /** The records with the category 對帳調整, in the order of adding. */
    fun adjustmentRecords(): List<Transaction> {
        val ids = categoryRepo.getAll().filter { it.fixed && it.name == "對帳調整" }.map { it.id }.toSet()
        return transactionRepo.getAll().filter { it.categoryId in ids }.sortedBy { it.createdOrder }
    }

    fun adjustmentCategory(type: CategoryType): Category =
        categoryRepo.getAll().single { it.fixed && it.name == "對帳調整" && it.type == type }
}
