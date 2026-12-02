package com.accountingapp.domain

import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.CardPaymentRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository

/** The records of a list, read only: a figure of a month or of a date is calculated from the records read once. */
internal class ReadOnlyTransactionRepository(private val records: List<Transaction>) : TransactionRepository {
    override fun get(id: String): Transaction? = records.firstOrNull { it.id == id }
    override fun getAll(): List<Transaction> = records
    override fun getAllWithItems(): List<Transaction> = records
    override fun save(transaction: Transaction) = throw UnsupportedOperationException("read only")
    override fun delete(id: String) = throw UnsupportedOperationException("read only")
}

/** The payments of a list, read only. */
internal class ReadOnlyCardPaymentRepository(private val payments: List<CardPayment>) : CardPaymentRepository {
    override fun get(id: String): CardPayment? = payments.firstOrNull { it.id == id }
    override fun getAll(): List<CardPayment> = payments
    override fun getOf(cardId: String): List<CardPayment> = payments.filter { it.cardId == cardId }
    override fun save(payment: CardPayment) = throw UnsupportedOperationException("read only")
    override fun delete(id: String) = throw UnsupportedOperationException("read only")
}
