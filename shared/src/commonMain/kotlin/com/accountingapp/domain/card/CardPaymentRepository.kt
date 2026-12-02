package com.accountingapp.domain.card

interface CardPaymentRepository {
    fun get(id: String): CardPayment?

    /** Every payment in the order of the first save. */
    fun getAll(): List<CardPayment>

    /** The payments of one card in the order of the first save. */
    fun getOf(cardId: String): List<CardPayment>

    /** Adds the payment, or replaces the stored payment of the same id and keeps its place in the list. */
    fun save(payment: CardPayment)

    /** Removes the payment. A missing id changes nothing. */
    fun delete(id: String)
}

class InMemoryCardPaymentRepository : CardPaymentRepository {
    private val payments = linkedMapOf<String, CardPayment>()

    override fun get(id: String): CardPayment? = payments[id]
    override fun getAll(): List<CardPayment> = payments.values.toList()
    override fun getOf(cardId: String): List<CardPayment> = payments.values.filter { it.cardId == cardId }
    override fun save(payment: CardPayment) {
        payments[payment.id] = payment
    }
    override fun delete(id: String) {
        payments.remove(id)
    }
}
