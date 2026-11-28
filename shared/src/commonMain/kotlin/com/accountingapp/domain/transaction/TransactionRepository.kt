package com.accountingapp.domain.transaction

interface TransactionRepository {
    fun get(id: String): Transaction?

    /**
     * Every record without its line items: for a caller that needs only the record fields (a sum, a count, the next
     * order). A record of this list is safe to give to [save]: the stored items stay. Read the items with [get] or
     * [getAllWithItems].
     */
    fun getAll(): List<Transaction>

    /** Every record with its line items in the order of adding. */
    fun getAllWithItems(): List<Transaction>

    /**
     * Stores the record and replaces its line items with `transaction.lineItems`. A record that [getAll] gave keeps
     * the stored items.
     */
    fun save(transaction: Transaction)
    fun delete(id: String)
}

class InMemoryTransactionRepository : TransactionRepository {
    private val transactions = linkedMapOf<String, Transaction>()

    override fun get(id: String): Transaction? = transactions[id]
    override fun getAll(): List<Transaction> = transactions.values.map { it.copy(lineItems = ItemsNotRead) }
    override fun getAllWithItems(): List<Transaction> = transactions.values.toList()
    override fun save(transaction: Transaction) {
        val kept = if (transaction.lineItems === ItemsNotRead) transactions[transaction.id]?.lineItems.orEmpty() else transaction.lineItems
        transactions[transaction.id] = transaction.copy(lineItems = kept)
    }
    override fun delete(id: String) {
        transactions.remove(id)
    }
}
