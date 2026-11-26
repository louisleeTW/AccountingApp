package com.accountingapp.domain.transaction

interface TransactionRepository {
    fun get(id: String): Transaction?

    /** Every record without its line items: for a caller that needs only the record fields (a sum, a count, the next order). */
    fun getAll(): List<Transaction>

    /** Every record with its line items in the order of adding. */
    fun getAllWithItems(): List<Transaction>

    fun save(transaction: Transaction)
    fun delete(id: String)
}

class InMemoryTransactionRepository : TransactionRepository {
    private val transactions = linkedMapOf<String, Transaction>()

    override fun get(id: String): Transaction? = transactions[id]
    override fun getAll(): List<Transaction> = transactions.values.map { it.copy(lineItems = emptyList()) }
    override fun getAllWithItems(): List<Transaction> = transactions.values.toList()
    override fun save(transaction: Transaction) {
        transactions[transaction.id] = transaction
    }
    override fun delete(id: String) {
        transactions.remove(id)
    }
}
