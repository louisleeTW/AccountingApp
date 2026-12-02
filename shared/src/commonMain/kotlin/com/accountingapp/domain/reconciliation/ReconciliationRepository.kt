package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.YearMonth

interface ReconciliationRepository {
    fun get(key: ReconciliationKey): ReconciliationEntry?

    /** Every entry in the order of the first save. */
    fun getAll(): List<ReconciliationEntry>

    /** The entries of one month. */
    fun getOfMonth(month: YearMonth): List<ReconciliationEntry>

    /** Adds the entry, or replaces the stored entry of the same key and keeps its place in the list. */
    fun save(entry: ReconciliationEntry)
}

class InMemoryReconciliationRepository : ReconciliationRepository {
    private val entries = linkedMapOf<ReconciliationKey, ReconciliationEntry>()

    override fun get(key: ReconciliationKey): ReconciliationEntry? = entries[key]
    override fun getAll(): List<ReconciliationEntry> = entries.values.toList()
    override fun getOfMonth(month: YearMonth): List<ReconciliationEntry> = entries.values.filter { it.key.month == month }
    override fun save(entry: ReconciliationEntry) {
        entries[entry.key] = entry
    }
}
