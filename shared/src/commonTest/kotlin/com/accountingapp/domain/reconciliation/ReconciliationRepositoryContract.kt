package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The contract that every [ReconciliationRepository] passes: the in-memory one and the SQLDelight one. */
abstract class ReconciliationRepositoryContract {
    abstract fun newRepository(): ReconciliationRepository

    private fun entry(
        id: String = "account-1",
        month: YearMonth = month(2026, 10),
        actual: Long = 1_000,
        status: ReconciliationStatus = ReconciliationStatus.UNRECONCILED,
        date: CalendarDate? = null,
        card: Boolean = false,
    ) = ReconciliationEntry(
        ReconciliationKey(if (card) ReconciliationTarget.OfCard(id) else ReconciliationTarget.OfAccount(id), month), actual, status, date,
    )

    @Test
    fun aSavedEntryIsReadBackWithEveryField() {
        val repository = newRepository()
        val saved = entry("account-7", month(2099, 12), actual = -999_999_999, status = ReconciliationStatus.RECONCILED, date = day(2099, 12, 31))

        repository.save(saved)

        assertEquals(saved, repository.get(saved.key))
    }

    @Test
    fun anEntryWithNoDateIsReadBackWithNoDate() {
        val repository = newRepository()
        val saved = entry(date = null)

        repository.save(saved)

        assertNull(repository.get(saved.key)!!.reconcileDate)
    }

    @Test
    fun anEntryThatWasNeverSavedIsNull() {
        assertNull(newRepository().get(entry().key))
    }

    @Test
    fun aSecondSaveOfTheSameKeyReplacesTheEntryAndKeepsOneRow() {
        val repository = newRepository()
        repository.save(entry(actual = 1_000))

        repository.save(entry(actual = 2_500, status = ReconciliationStatus.RECONCILED, date = day(2026, 11, 5)))

        assertEquals(1, repository.getAll().size)
        assertEquals(2_500L, repository.get(entry().key)!!.actualAmount)
        assertEquals(ReconciliationStatus.RECONCILED, repository.get(entry().key)!!.status)
    }

    @Test
    fun anAccountAndACardWithTheSameIdAreTwoEntries() {
        val repository = newRepository()
        repository.save(entry("x-1", actual = 1))
        repository.save(entry("x-1", actual = 2, card = true))

        assertEquals(1L, repository.get(entry("x-1").key)!!.actualAmount)
        assertEquals(2L, repository.get(entry("x-1", card = true).key)!!.actualAmount)
        assertEquals(2, repository.getAll().size)
    }

    @Test
    fun twoMonthsOfOneObjectAreTwoEntries() {
        val repository = newRepository()
        repository.save(entry(month = month(2026, 9), actual = 1))
        repository.save(entry(month = month(2026, 10), actual = 2))

        assertEquals(1L, repository.get(entry(month = month(2026, 9)).key)!!.actualAmount)
        assertEquals(2L, repository.get(entry(month = month(2026, 10)).key)!!.actualAmount)
    }

    @Test
    fun getOfMonthGivesOnlyTheEntriesOfThatMonth() {
        val repository = newRepository()
        repository.save(entry("account-1", month(2026, 10)))
        repository.save(entry("account-2", month(2026, 9)))
        repository.save(entry("card-1", month(2026, 10), card = true))
        repository.save(entry("account-3", month(2027, 10)))

        assertEquals(setOf("account-1", "card-1"), repository.getOfMonth(month(2026, 10)).map { it.key.target.id }.toSet())
        assertEquals(emptyList(), repository.getOfMonth(month(2026, 8)))
    }

    @Test
    fun getAllGivesTheEntriesInTheOrderOfTheFirstSaveAndAReplaceKeepsThePlace() {
        val repository = newRepository()
        repository.save(entry("account-2"))
        repository.save(entry("account-1"))
        repository.save(entry("account-2", actual = 5))

        assertEquals(listOf("account-2", "account-1"), repository.getAll().map { it.key.target.id })
        assertEquals(5L, repository.getAll().first().actualAmount)
    }

    @Test
    fun aNegativeActualAmountAndAnActualAmountOfZeroAreKept() {
        val repository = newRepository()
        repository.save(entry("account-1", actual = -250))
        repository.save(entry("account-2", actual = 0))

        assertEquals(-250L, repository.get(entry("account-1").key)!!.actualAmount)
        assertEquals(0L, repository.get(entry("account-2").key)!!.actualAmount)
    }
}
