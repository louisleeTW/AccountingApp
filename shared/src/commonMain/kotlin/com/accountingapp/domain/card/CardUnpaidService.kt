package com.accountingapp.domain.card

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainError
import com.accountingapp.domain.fail
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType

/**
 * The amounts and the dates of one card for a day. All amounts are TWD.
 * [unpaid] can be below 0 (the card is overpaid, see [overpaid]).
 * A card with a closing day has [currentDue] (本期應繳), [notYetBilled] (未出帳) and [latestStatementDate]; a card with a
 * closing day and a due day has [nextDueDate]. The others are null.
 */
data class CardUnpaid(
    val card: Card,
    val unpaid: Long,
    val currentDue: Long?,
    val notYetBilled: Long?,
    val latestStatementDate: CalendarDate?,
    val nextDueDate: CalendarDate?,
) {
    /** The overpaid amount (溢繳) as a positive number; 0 when the unpaid amount is 0 or more. */
    val overpaid: Long get() = if (unpaid < 0) -unpaid else 0

    val isOverpaid: Boolean get() = unpaid < 0
}

/**
 * The unpaid amount of a card = the initial unpaid amount + the card expenses - the refunds - the payments, by the
 * credited amount (入帳金額) of each record, over all dates (a record after today counts). An archived card has one too.
 * 本期應繳 = the larger of 0 and (the initial unpaid amount + the card expenses dated on or before the latest statement
 * date - the refunds dated on or before it - all payments); 未出帳 = the unpaid amount - 本期應繳.
 */
class CardUnpaidService(
    private val cards: CardRepository,
    private val transactions: TransactionRepository,
    private val payments: CardPaymentRepository,
) {
    fun of(cardId: String, today: CalendarDate): CardUnpaid {
        val card = cards.get(cardId) ?: fail(DomainError.CardNotFound)
        return compute(card, transactions.getAll(), payments.getAll(), today)
    }

    /** Every card, also an archived one, in the order of the stored cards. */
    fun all(today: CalendarDate): List<CardUnpaid> {
        val records = transactions.getAll()
        val paid = payments.getAll()
        return cards.getAll().map { compute(it, records, paid, today) }
    }

    private fun compute(card: Card, records: List<Transaction>, allPayments: List<CardPayment>, today: CalendarDate): CardUnpaid {
        val cardRecords = records.filter { it.cardId == card.id }
        val paid = allPayments.filter { it.cardId == card.id }.sumOf { it.amount }
        val unpaid = card.initialUnpaid + cardRecords.sumOf(::signedCredit) - paid
        val closingDay = card.closingDay
            ?: return CardUnpaid(card, unpaid, currentDue = null, notYetBilled = null, latestStatementDate = null, nextDueDate = null)
        val statementDate = CardStatementDates.latestStatementDate(closingDay, today)
        val billed = card.initialUnpaid + cardRecords.filter { it.date <= statementDate }.sumOf(::signedCredit) - paid
        val currentDue = maxOf(0L, billed)
        return CardUnpaid(
            card = card,
            unpaid = unpaid,
            currentDue = currentDue,
            notYetBilled = unpaid - currentDue,
            latestStatementDate = statementDate,
            nextDueDate = card.dueDay?.let { CardStatementDates.nextDueDate(it, today) },
        )
    }

    /** The credited amount of a card expense, or minus the credited amount of a refund. */
    private fun signedCredit(record: Transaction): Long {
        val credited = requireNotNull(record.creditedTwd)
        return if (record.type == TransactionType.EXPENSE) credited else -credited
    }
}
