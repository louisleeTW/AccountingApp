package com.accountingapp.domain.card

import com.accountingapp.domain.Amounts
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.SequentialIds
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.fail
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.reconciliation.ReconciliationReset
import com.accountingapp.domain.transaction.AtomicWrite
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionRepository
import kotlin.time.Clock

/**
 * Adds, edits, and deletes the payments of cards (信用卡-繳款.md). A payment can be added only for a card that is not
 * archived; an edit and a delete also work for an archived card. The balance of the deduct account and the unpaid
 * amount of the card follow from the stored payments ([com.accountingapp.domain.balance.BalanceService], [CardUnpaidService]).
 * [clock] gives the save time in milliseconds; each save gets a time later than every stored one.
 */
class CardPaymentService(
    private val repository: CardPaymentRepository,
    private val cards: CardRepository,
    private val accounts: AccountRepository,
    private val newId: () -> String = SequentialIds("payment") { repository.getAll().map { it.id } },
    private val clock: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    /** The records, whose add orders share one sequence with the payments. The services of the app always give it. */
    private val records: TransactionRepository = InMemoryTransactionRepository(),
    /** Told of each stored change, in the same unit of writes: the card and the deduct account of the month go back to not reconciled. */
    private val reconciliation: ReconciliationReset = ReconciliationReset.None,
    /** Runs the write of a payment and the reset of the reconciled months as one unit; the storage gives a database transaction. */
    private val atomic: AtomicWrite = AtomicWrite.None,
) {
    fun get(id: String): CardPayment? = repository.get(id)

    /** The payments of one card in the order of the first save. */
    fun list(cardId: String): List<CardPayment> = repository.getOf(cardId)

    /** The checks run in the order of [check]. */
    fun add(cardId: String, draft: CardPaymentDraft): CardPayment {
        check(cardId, draft)
        val payment = draft.toPayment(id = newId(), cardId = cardId, createdOrder = nextCreatedOrder(), savedAt = nextSavedAt())
        atomic.run {
            repository.save(payment)
            reconciliation.afterPaymentChange(listOf(payment))
        }
        return payment
    }

    /**
     * The card of the payment never changes. The payment may keep a deduct account that is archived now. The checks run
     * in this order: the payment exists, then the order of [check].
     */
    fun edit(id: String, draft: CardPaymentDraft): CardPayment {
        val original = repository.get(id) ?: fail(DomainError.PaymentNotFound)
        check(original.cardId, draft, original)
        val payment = draft.toPayment(id = id, cardId = original.cardId, createdOrder = original.createdOrder, savedAt = nextSavedAt())
        atomic.run {
            repository.save(payment)
            reconciliation.afterPaymentChange(listOf(original, payment))
        }
        return payment
    }

    fun delete(id: String) {
        val original = repository.get(id) ?: fail(DomainError.PaymentNotFound)
        atomic.run {
            repository.delete(id)
            reconciliation.afterPaymentChange(listOf(original))
        }
    }

    /**
     * Checks the values of a draft as [add] does ([original] null) or as [edit] does ([original] the stored payment, whose
     * card may be archived and whose account may be archived). The order: the card exists, the card is not archived
     * (only for an add), the amount (1 to 999,999,999), the note (at most 100 characters), the account (chosen, exists, is a
     * TWD account that is not a points account, is not archived unless it is the account of [original]).
     */
    fun check(cardId: String, draft: CardPaymentDraft, original: CardPayment? = null) {
        val card = cards.get(cardId) ?: fail(DomainError.CardNotFound)
        if (card.archived && original == null) fail(DomainError.CardArchived)
        if (draft.amount !in 1..Amounts.MAX_INPUT) fail(DomainError.AmountOutOfRange)
        if (draft.note.length > MAX_NOTE_LENGTH) fail(DomainError.NoteTooLong)
        val accountId = draft.accountId ?: fail(DomainError.AccountRequired)
        val account = accounts.get(accountId) ?: fail(DomainError.AccountNotFound)
        if (account.isPoints || account.currency != Currency.TWD) fail(DomainError.PaymentAccountInvalid)
        if (account.archived && accountId != original?.accountId) fail(DomainError.AccountArchived)
    }

    /** One number above every card payment and every record, so that the two kinds can be sorted by the order of adding. */
    private fun nextCreatedOrder(): Long =
        maxOf(repository.getAll().maxOfOrNull { it.createdOrder } ?: 0, records.getAll().maxOfOrNull { it.createdOrder } ?: 0) + 1

    private fun nextSavedAt(): Long = maxOf(clock(), (repository.getAll().maxOfOrNull { it.savedAt } ?: 0) + 1)

    private fun CardPaymentDraft.toPayment(id: String, cardId: String, createdOrder: Long, savedAt: Long) = CardPayment(
        id = id,
        cardId = cardId,
        amount = amount,
        date = date,
        accountId = requireNotNull(accountId),
        note = note,
        createdOrder = createdOrder,
        savedAt = savedAt,
    )

    companion object {
        const val MAX_NOTE_LENGTH = 100
    }
}
