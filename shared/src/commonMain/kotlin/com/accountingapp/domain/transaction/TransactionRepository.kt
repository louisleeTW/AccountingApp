package com.accountingapp.domain.transaction

interface TransactionRepository {
    fun get(id: String): Transaction?
    fun getAll(): List<Transaction>
    fun save(transaction: Transaction)
    fun delete(id: String)
}

class InMemoryTransactionRepository : TransactionRepository {
    private val transactions = linkedMapOf<String, Transaction>()

    override fun get(id: String): Transaction? = transactions[id]
    override fun getAll(): List<Transaction> = transactions.values.toList()
    override fun save(transaction: Transaction) {
        transactions[transaction.id] = transaction
    }
    override fun delete(id: String) {
        transactions.remove(id)
    }
}
