package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionType

/**
 * What the record and payment services tell the reconciliation after they stored a change (每月對帳.md 紀錄變更與對帳狀態). The services call it
 * inside the unit of writes of the change, so the change and the status go together.
 */
interface ReconciliationReset {
    /** Records that were added, edited (the record before and after), deleted, or generated, with the cash rewards that followed them. */
    fun afterRecordChange(records: List<Transaction>)

    /** Payments that were added, edited (the payment before and after), or deleted. */
    fun afterPaymentChange(payments: List<CardPayment>)

    /** No reconciliation: the services of the tests of records alone. */
    object None : ReconciliationReset {
        override fun afterRecordChange(records: List<Transaction>) {}
        override fun afterPaymentChange(payments: List<CardPayment>) {}
    }
}

/**
 * Sets each reconciled month that a changed record or payment affects back to not reconciled and keeps its actual amount and date.
 *
 * The objects of a record: an income or expense of an account affects the account; a card expense or refund the card (a cash reward
 * is an income record of its own, so its account is affected through it); a transfer both accounts; a payment the card and the deduct
 * account. A card uses the calendar month of the date. A points account is no object, so its records (never in a record of this kind)
 * and a points reward affect nothing.
 */
class ReconciliationStatusTracker(
    private val repository: ReconciliationRepository,
    private val accounts: AccountRepository,
) : ReconciliationReset {
    /** The objects and months that [record] affects. */
    fun keysOf(record: Transaction): Set<ReconciliationKey> {
        val month = record.date.yearMonth
        val cardId = record.cardId
        return when {
            cardId != null -> setOf(ReconciliationKey(ReconciliationTarget.OfCard(cardId), month))
            record.type == TransactionType.TRANSFER -> listOfNotNull(accountKey(record.accountId, month), record.toAccountId?.let { accountKey(it, month) }).toSet()
            else -> listOfNotNull(accountKey(record.accountId, month)).toSet()
        }
    }

    /** The objects and months that [payment] affects: its card and its deduct account. */
    fun keysOf(payment: CardPayment): Set<ReconciliationKey> {
        val month = payment.date.yearMonth
        return listOfNotNull(ReconciliationKey(ReconciliationTarget.OfCard(payment.cardId), month), accountKey(payment.accountId, month)).toSet()
    }

    override fun afterRecordChange(records: List<Transaction>) {
        reset(records.flatMapTo(linkedSetOf()) { keysOf(it) })
    }

    override fun afterPaymentChange(payments: List<CardPayment>) {
        reset(payments.flatMapTo(linkedSetOf()) { keysOf(it) })
    }

    private fun accountKey(accountId: String, month: YearMonth): ReconciliationKey? {
        val account = accounts.get(accountId) ?: return null
        return if (account.isPoints) null else ReconciliationKey(ReconciliationTarget.OfAccount(accountId), month)
    }

    private fun reset(keys: Collection<ReconciliationKey>) {
        for (key in keys) {
            val entry = repository.get(key) ?: continue
            if (entry.status == ReconciliationStatus.RECONCILED) repository.save(entry.copy(status = ReconciliationStatus.UNRECONCILED))
        }
    }
}
