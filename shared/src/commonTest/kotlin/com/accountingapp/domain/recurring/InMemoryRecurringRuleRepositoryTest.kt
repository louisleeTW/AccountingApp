package com.accountingapp.domain.recurring

import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class InMemoryRecurringRuleRepositoryTest : RecurringRuleRepositoryContract() {
    override fun newRepository(): Pair<RecurringRuleRepository, TransactionRepository> {
        val records = InMemoryTransactionRepository()
        return InMemoryRecurringRuleRepository(records) to records
    }

    @Test
    fun failedSaveAllKeepsNeitherTheRecordsNorTheRules() {
        val records = FlakyTransactionRepository(InMemoryTransactionRepository())
        val repository = InMemoryRecurringRuleRepository(records)
        val original = RecurringRule(
            id = "recurring-1", type = com.accountingapp.domain.transaction.TransactionType.EXPENSE, amount = 1,
            accountId = "account-1", categoryId = "category-1", period = RecurringPeriod.DAILY,
            startDate = date(2027, 3, 1), createdOrder = 1, anchorDate = date(2027, 3, 1),
        )
        repository.save(original)
        val record = Transaction(
            id = "transaction-1", type = original.type, date = date(2027, 3, 1), amount = 1, accountId = "account-1",
            categoryId = "category-1", createdOrder = 1, recurring = true,
        )
        records.onSave = { if (records.saveCount == 2) records.failOnSave = true }

        assertFailsWith<IllegalStateException> {
            repository.saveAll(
                listOf(record, record.copy(id = "transaction-2")),
                listOf(original.copy(lastProcessedDue = date(2027, 3, 2), generated = true)),
            )
        }

        assertEquals(emptyList(), records.getAll())
        assertEquals(original, repository.get("recurring-1"))
    }

    @Test
    fun failedSaveAllRestoresARecordThatItOverwrote() {
        val records = FlakyTransactionRepository(InMemoryTransactionRepository())
        val repository = InMemoryRecurringRuleRepository(records)
        val stored = Transaction(
            id = "transaction-1", type = com.accountingapp.domain.transaction.TransactionType.EXPENSE,
            date = date(2027, 3, 1), amount = 120, accountId = "account-1", categoryId = "category-1", createdOrder = 1,
        )
        records.save(stored)
        records.saveCount = 0
        // Only the second write fails, so that the restore of the first record can be written.
        records.onSave = { records.failOnSave = records.saveCount == 2 }

        assertFailsWith<IllegalStateException> {
            repository.saveAll(listOf(stored.copy(amount = 999), stored.copy(id = "transaction-2")), emptyList())
        }

        assertEquals(listOf(stored), records.getAll())
    }
}
