package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.balance.BalanceService
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.card.CardStatementDates
import com.accountingapp.domain.card.CardUnpaidService
import com.accountingapp.domain.category.CategoryRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.FixedCategories
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.points.PointsRecordRepository
import com.accountingapp.domain.transaction.AtomicWrite
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.math.absoluteValue

/**
 * The monthly reconciliation (每月對帳.md): the book amount, the actual amount, and the status of each account and card for a month.
 *
 * The objects are the active accounts that are not points accounts and the active cards. The book amount of an account is its balance, and
 * the book amount of a card is its unpaid amount, both from the records and payments dated on or before the comparison date of the month
 * (records after today count too); the rules of the balance and of the unpaid amount are those of [BalanceService] and [CardUnpaidService].
 *
 * The record changes that return a month to not reconciled are made by [ReconciliationStatusTracker], which the record and payment
 * services call. The adjustment record is saved with the status in one unit of writes ([atomic]).
 *
 * The checks of a call run in this order: the object is missing, the object is a points account, the object is archived, then the checks
 * of the call (see each function). A read ([rows], [rowOf]) checks only the first two.
 */
class ReconciliationService(
    private val repository: ReconciliationRepository,
    private val accounts: AccountRepository,
    private val cards: CardRepository,
    private val categories: CategoryRepository,
    private val transactionRecords: TransactionRepository,
    private val payments: CardPaymentRepository,
    private val pointsRecords: PointsRecordRepository,
    /** Saves the adjustment record, with its checks and its reset of the statuses. */
    private val transactions: TransactionService,
    /** Runs the adjustment record and the status as one unit; the storage gives a database transaction. */
    private val atomic: AtomicWrite = AtomicWrite.None,
) {
    private val balances = BalanceService(accounts, transactionRecords, pointsRecords, payments)
    private val tracker = ReconciliationStatusTracker(repository, accounts)

    /**
     * The objects and months that a change of [records] touches (the table of 每月對帳.md 紀錄變更與對帳狀態, for the records before and after a
     * change) and that are reconciled now, for the reminder before a save or a delete of a user. Sorted by name without regard to letter
     * case, then by month, then an account before a card. Nothing is written.
     */
    fun reconciledByRecords(records: List<Transaction>): List<ReconciledObject> =
        reconciledAmong(records.flatMapTo(linkedSetOf()) { tracker.keysOf(it) })

    /** The same for [cardPayments] (a payment touches its card and its deduct account). */
    fun reconciledByPayments(cardPayments: List<CardPayment>): List<ReconciledObject> =
        reconciledAmong(cardPayments.flatMapTo(linkedSetOf()) { tracker.keysOf(it) })

    private fun reconciledAmong(keys: Set<ReconciliationKey>): List<ReconciledObject> = keys
        .filter { repository.get(it)?.status == ReconciliationStatus.RECONCILED }
        .mapNotNull { key ->
            val name = when (val target = key.target) {
                is ReconciliationTarget.OfAccount -> accounts.get(target.id)?.name
                is ReconciliationTarget.OfCard -> cards.get(target.id)?.name
            }
            name?.let { ReconciledObject(key, it) }
        }
        .sortedWith(compareBy({ it.name.lowercase() }, { it.key.month }, { it.key.target is ReconciliationTarget.OfCard }, { it.key.target.id }))

    /** The lines of [month]: the accounts first, then the cards, each group by name without regard to letter case. */
    fun rows(month: YearMonth): List<ReconciliationRow> {
        val records = transactionRecords.getAll()
        val paid = payments.getAll()
        val entries = repository.getOfMonth(month).associateBy { it.key }
        val accountRows = accounts.getAll().filter { !it.archived && !it.isPoints }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
            .map { rowOf(Subject.OfAccount(it), month, entries[ReconciliationKey(ReconciliationTarget.OfAccount(it.id), month)], records, paid) }
        val cardRows = cards.getAll().filter { !it.archived }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
            .map { rowOf(Subject.OfCard(it), month, entries[ReconciliationKey(ReconciliationTarget.OfCard(it.id), month)], records, paid) }
        return accountRows + cardRows
    }

    /** The line of one object and month, also for an archived object. */
    fun rowOf(target: ReconciliationTarget, month: YearMonth): ReconciliationRow = rowOf(resolve(target), month)

    /**
     * Saves the actual amount of the month. The month is reconciled with the date [today] when the difference is 0; else it stays not
     * reconciled and keeps its date. The checks: the object, the month is after the month of [today], the month is reconciled already, then the
     * range of the amount (minus 999,999,999 to 999,999,999, in the unit of the object; .99 more for a decimal currency).
     */
    fun saveActual(target: ReconciliationTarget, month: YearMonth, actualAmount: Long, today: CalendarDate): ReconciliationRow {
        val subject = resolveActive(target)
        checkMonth(month, today)
        val key = ReconciliationKey(target, month)
        // The book amount and the status are read and written in one unit, so a record write cannot fall between them.
        atomic.run {
            val current = repository.get(key)
            if (current?.status == ReconciliationStatus.RECONCILED) fail(DomainError.ReconciliationAlreadyReconciled)
            val limit = ReconciliationLimits.maxActual(subject.currency)
            if (actualAmount !in -limit..limit) fail(DomainError.ReconciliationActualOutOfRange)
            val reconciled = actualAmount == rowOf(subject, month).bookAmount
            repository.save(
                ReconciliationEntry(
                    key = key,
                    actualAmount = actualAmount,
                    status = if (reconciled) ReconciliationStatus.RECONCILED else ReconciliationStatus.UNRECONCILED,
                    reconcileDate = if (reconciled) today else current?.reconcileDate,
                ),
            )
        }
        return rowOf(subject, month)
    }

    /**
     * Creates the adjustment record of the difference that the user saw ([expectedDifference]) and makes the month reconciled with the date
     * [today]; the record and the status are written together or not at all. The checks: the object, the month, [expectedDifference] is 0, the
     * difference is not [expectedDifference] (also while no actual amount exists), the month is reconciled, the difference is above
     * 999,999,999 whole units, then the fixed category 對帳調整 is missing.
     */
    fun createAdjustment(target: ReconciliationTarget, month: YearMonth, expectedDifference: Long, today: CalendarDate): Transaction {
        val subject = resolveActive(target)
        checkMonth(month, today)
        if (expectedDifference == 0L) fail(DomainError.ReconciliationNoDifference)
        // The checks read the data inside the unit of writes, so a write between the check and the save cannot pass unseen.
        return atomic.run {
            val row = rowOf(subject, month)
            if (row.difference != expectedDifference) fail(DomainError.ReconciliationDifferenceChanged)
            if (row.status == ReconciliationStatus.RECONCILED) fail(DomainError.ReconciliationAlreadyReconciled)
            if (row.differenceTooLargeToAdjust) fail(DomainError.ReconciliationDifferenceTooLarge)
            val draft = adjustmentDraft(subject, row, expectedDifference)
            val entry = requireNotNull(repository.get(ReconciliationKey(target, month)))
            val created = transactions.add(draft)
            repository.save(entry.copy(status = ReconciliationStatus.RECONCILED, reconcileDate = today))
            created
        }
    }

    /** Sets a reconciled month back to not reconciled and keeps its actual amount and its date. A month that is not reconciled is refused. */
    fun cancel(target: ReconciliationTarget, month: YearMonth) {
        resolveActive(target)
        val entry = repository.get(ReconciliationKey(target, month))
        if (entry == null || entry.status != ReconciliationStatus.RECONCILED) fail(DomainError.ReconciliationNotReconciled)
        repository.save(entry.copy(status = ReconciliationStatus.UNRECONCILED))
    }

    // ---- the adjustment record ----

    /**
     * An account: an income when the difference is above 0, else an expense, of the absolute difference in the currency of the account, dated
     * on the comparison date, with the latest rate of a foreign account. A card: a card expense when the difference is above 0, else a refund,
     * in TWD on the bound account of the card, dated on the comparison date. The category is the fixed 對帳調整 of the type; the note, the
     * store, and the items are empty, and the reward of a card record in this category is 0.
     */
    private fun adjustmentDraft(subject: Subject, row: ReconciliationRow, difference: Long): TransactionDraft {
        val positive = difference > 0
        val type = when (subject) {
            is Subject.OfAccount -> if (positive) TransactionType.INCOME else TransactionType.EXPENSE
            is Subject.OfCard -> if (positive) TransactionType.EXPENSE else TransactionType.INCOME
        }
        val categoryType = if (type == TransactionType.INCOME) CategoryType.INCOME else CategoryType.EXPENSE
        val category = FixedCategories.find(categories.getAll(), categoryType, FixedCategories.RECONCILIATION_ADJUSTMENT)
            ?: fail(DomainError.FixedCategoryMissing)
        return when (subject) {
            is Subject.OfAccount -> TransactionDraft(
                type = type,
                date = row.compareDate,
                amount = difference.absoluteValue,
                accountId = subject.account.id,
                categoryId = category.id,
                rate = if (subject.account.currency.isForeign) balances.latestRateOf(subject.account.id) else null,
            )
            is Subject.OfCard -> TransactionDraft(
                type = type,
                date = row.compareDate,
                amount = difference.absoluteValue,
                accountId = subject.card.boundAccountId,
                categoryId = category.id,
                cardId = subject.card.id,
            )
        }
    }

    // ---- the lines ----

    private sealed interface Subject {
        val name: String
        val currency: Currency

        class OfAccount(val account: Account) : Subject {
            override val name get() = account.name
            override val currency get() = account.currency
        }

        class OfCard(val card: Card) : Subject {
            override val name get() = card.name
            override val currency get() = Currency.TWD
        }

        val target: ReconciliationTarget
            get() = when (this) {
                is OfAccount -> ReconciliationTarget.OfAccount(account.id)
                is OfCard -> ReconciliationTarget.OfCard(card.id)
            }
    }

    private fun rowOf(subject: Subject, month: YearMonth): ReconciliationRow =
        rowOf(subject, month, repository.get(ReconciliationKey(subject.target, month)), transactionRecords.getAll(), payments.getAll())

    private fun rowOf(
        subject: Subject,
        month: YearMonth,
        entry: ReconciliationEntry?,
        records: List<Transaction>,
        paid: List<CardPayment>,
    ): ReconciliationRow {
        val lastDay = CalendarDate(month.year, month.month, month.lengthInDays())
        val compareDate = when (subject) {
            is Subject.OfAccount -> lastDay
            is Subject.OfCard -> subject.card.closingDay?.let { CardStatementDates.dayOf(month, it) } ?: lastDay
        }
        val upTo = ListTransactions(records.filter { it.date <= compareDate })
        val paidUpTo = ListPayments(paid.filter { it.date <= compareDate })
        val (book, kind) = when (subject) {
            is Subject.OfAccount ->
                BalanceService(accounts, upTo, pointsRecords, paidUpTo).balanceOf(subject.account.id) to ReconciliationAmountKind.ACCOUNT_BALANCE
            is Subject.OfCard ->
                CardUnpaidService(cards, upTo, paidUpTo).of(subject.card.id, compareDate).unpaid to
                    if (subject.card.closingDay != null) ReconciliationAmountKind.CARD_STATEMENT else ReconciliationAmountKind.CARD_END_UNPAID
        }
        return ReconciliationRow(
            target = subject.target,
            name = subject.name,
            month = month,
            compareDate = compareDate,
            currency = subject.currency,
            amountKind = kind,
            bookAmount = book,
            actualAmount = entry?.actualAmount,
            status = entry?.status ?: ReconciliationStatus.UNRECONCILED,
            reconcileDate = entry?.reconcileDate,
        )
    }

    private fun resolve(target: ReconciliationTarget): Subject = when (target) {
        is ReconciliationTarget.OfAccount -> {
            val account = accounts.get(target.id) ?: fail(DomainError.AccountNotFound)
            if (account.isPoints) fail(DomainError.ReconciliationObjectInvalid)
            Subject.OfAccount(account)
        }
        is ReconciliationTarget.OfCard -> Subject.OfCard(cards.get(target.id) ?: fail(DomainError.CardNotFound))
    }

    private fun resolveActive(target: ReconciliationTarget): Subject {
        val subject = resolve(target)
        when (subject) {
            is Subject.OfAccount -> if (subject.account.archived) fail(DomainError.AccountArchived)
            is Subject.OfCard -> if (subject.card.archived) fail(DomainError.CardArchived)
        }
        return subject
    }

    /** A month can be reconciled up to the month of today, never a future month. */
    private fun checkMonth(month: YearMonth, today: CalendarDate) {
        if (month > today.yearMonth) fail(DomainError.ReconciliationMonthInFuture)
    }
}

/** One object in a reconciled month that a change touches, with the name that the reminder shows. */
data class ReconciledObject(val key: ReconciliationKey, val name: String)

/** The records of a list, read only: the book amount of a month is calculated from the records up to its comparison date. */
private class ListTransactions(private val records: List<Transaction>) : TransactionRepository {
    override fun get(id: String): Transaction? = records.firstOrNull { it.id == id }
    override fun getAll(): List<Transaction> = records
    override fun getAllWithItems(): List<Transaction> = records
    override fun save(transaction: Transaction) = throw UnsupportedOperationException("read only")
    override fun delete(id: String) = throw UnsupportedOperationException("read only")
}

/** The payments of a list, read only. */
private class ListPayments(private val payments: List<CardPayment>) : CardPaymentRepository {
    override fun get(id: String): CardPayment? = payments.firstOrNull { it.id == id }
    override fun getAll(): List<CardPayment> = payments
    override fun getOf(cardId: String): List<CardPayment> = payments.filter { it.cardId == cardId }
    override fun save(payment: CardPayment) = throw UnsupportedOperationException("read only")
    override fun delete(id: String) = throw UnsupportedOperationException("read only")
}
