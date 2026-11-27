package com.accountingapp.domain.recurring

import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Behavior that every [RecurringRuleRepository] implementation must have. The record store is the one that it writes to. */
abstract class RecurringRuleRepositoryContract {
    /** A repository and the record repository that holds the records which it saves. */
    abstract fun newRepository(): Pair<RecurringRuleRepository, TransactionRepository>

    private fun rule(id: String, order: Long, state: RecurringState = RecurringState.ACTIVE) = RecurringRule(
        id = id,
        type = TransactionType.EXPENSE,
        amount = 120,
        accountId = "account-1",
        categoryId = "category-1",
        period = RecurringPeriod.MONTHLY,
        startDate = date(2027, 1, 31),
        note = "房租",
        state = state,
        createdOrder = order,
        anchorDate = date(2027, 1, 31),
    )

    private fun record(id: String, order: Long) = Transaction(
        id = id, type = TransactionType.EXPENSE, date = date(2027, 3, 1), amount = 120, accountId = "account-1",
        categoryId = "category-1", note = "房租", createdOrder = order, recurring = true,
    )

    @Test
    fun emptyRepositoryHasNoRules() {
        val (repository, _) = newRepository()

        assertEquals(emptyList(), repository.getAll())
        assertNull(repository.get("recurring-1"))
    }

    @Test
    fun savedRuleReadsBackWithAllItsValues() {
        val (repository, _) = newRepository()
        val transfer = RecurringRule(
            id = "recurring-2", type = TransactionType.TRANSFER, amount = 5_000, accountId = "account-1",
            toAccountId = "account-2", period = RecurringPeriod.YEARLY, startDate = date(2028, 2, 29),
            state = RecurringState.PAUSED, createdOrder = 7, anchorDate = date(2029, 2, 28),
            lastProcessedDue = date(2029, 2, 28), generated = true,
        )

        repository.save(rule("recurring-1", 1))
        repository.save(transfer)

        assertEquals(rule("recurring-1", 1), repository.get("recurring-1"))
        assertEquals(transfer, repository.get("recurring-2"))
    }

    @Test
    fun aRateAboveTheLimitThatWasStoredReadsBackAsItIsWithNoError() {
        val (repository, _) = newRepository()
        // The services refuse a rate above 9,999.999999; a stored value is read as it is (decision requirement 7).
        val aboveLimit = rule("recurring-1", 1).copy(rate = ExchangeRate.ofMicros(10_000_000_000L))
        val atLimit = rule("recurring-2", 2).copy(rate = ExchangeRate.ofMicros(9_999_999_999L))

        repository.save(aboveLimit)
        repository.save(atLimit)

        assertEquals(10_000_000_000L, repository.get("recurring-1")!!.rate!!.micros)
        assertEquals(aboveLimit, repository.get("recurring-1"))
        assertEquals(9_999_999_999L, repository.get("recurring-2")!!.rate!!.micros)
        assertEquals(
            listOf(10_000_000_000L, 9_999_999_999L),
            repository.getAll().map { it.rate!!.micros },
        )
    }

    @Test
    fun getAllKeepsTheOrderOfTheFirstSave() {
        val (repository, _) = newRepository()
        repository.save(rule("recurring-2", 2))
        repository.save(rule("recurring-1", 1))

        repository.save(rule("recurring-2", 2, RecurringState.PAUSED))

        assertEquals(listOf("recurring-2", "recurring-1"), repository.getAll().map { it.id })
        assertEquals(RecurringState.PAUSED, repository.get("recurring-2")!!.state)
    }

    @Test
    fun deletedRuleIsGoneAndOthersStay() {
        val (repository, _) = newRepository()
        repository.save(rule("recurring-1", 1))
        repository.save(rule("recurring-2", 2))

        repository.delete("recurring-1")

        assertEquals(listOf("recurring-2"), repository.getAll().map { it.id })
    }

    @Test
    fun saveAllWritesRecordsAndRulesTogether() {
        val (repository, records) = newRepository()
        repository.save(rule("recurring-1", 1))
        val updated = rule("recurring-1", 1).copy(lastProcessedDue = date(2027, 3, 1), generated = true)

        repository.saveAll(listOf(record("transaction-1", 1), record("transaction-2", 2)), listOf(updated))

        assertEquals(updated, repository.get("recurring-1"))
        assertEquals(listOf("transaction-1", "transaction-2"), records.getAll().map { it.id })
        assertEquals(true, records.get("transaction-1")!!.recurring)
    }

    @Test
    fun deletedRuleKeepsRecordsOfItsRun() {
        val (repository, records) = newRepository()
        repository.saveAll(listOf(record("transaction-1", 1)), listOf(rule("recurring-1", 1)))

        repository.delete("recurring-1")

        assertEquals(1, records.getAll().size)
        assertEquals(true, records.get("transaction-1")!!.recurring)
    }
}
