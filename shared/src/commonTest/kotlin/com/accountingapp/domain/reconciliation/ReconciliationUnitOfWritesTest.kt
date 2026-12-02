package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.transaction.AtomicWrite
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 每月對帳.md 狀態 and 調整紀錄: the checks of a write read the data inside the unit of writes, so a write that comes between the check and the
 * save cannot pass unseen. The unit of the test runs [before] once, at the start of the first unit, as a second tap or a record write that
 * arrives at that moment.
 */
class ReconciliationUnitOfWritesTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)
    private val bank = world.current("活存", 10_000)

    private class InjectingAtomicWrite(private val before: () -> Unit) : AtomicWrite {
        var injected = false
            private set

        override fun <T> run(block: () -> T): T {
            if (!injected) {
                injected = true
                before()
            }
            return block()
        }
    }

    private fun serviceWith(atomic: AtomicWrite) = ReconciliationService(
        repository = world.entryRepo, accounts = world.accountRepo, cards = world.cardRepo, categories = world.categoryRepo,
        transactionRecords = world.transactionRepo, payments = world.paymentRepo, pointsRecords = world.pointsRepo,
        transactions = world.transactions, atomic = atomic,
    )

    @Test
    fun aSecondAdjustmentOfTheSameDifferenceThatArrivesAfterTheFirstCheckIsRefusedAndOnlyOneRecordExists() {
        world.expense(bank, 500, day(2026, 10, 5))
        world.saveActual(bank, october, 9_400)
        val atomic = InjectingAtomicWrite { world.adjust(world.target(bank), october, -100) }
        val secondTap = serviceWith(atomic)

        val error = errorOf { secondTap.createAdjustment(world.target(bank), october, -100, world.today) }

        assertTrue(atomic.injected)
        assertEquals(DomainError.ReconciliationDifferenceChanged, error)
        assertEquals(1, world.adjustmentRecords().size)
        val row = world.rowOf(bank, october)
        assertEquals(9_400L, row.bookAmount)
        assertEquals(0L, row.difference)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(world.today, row.reconcileDate)
    }

    @Test
    fun aRecordStoredBetweenTheBookAmountAndTheStatusSaveKeepsTheMonthNotReconciled() {
        world.expense(bank, 500, day(2026, 10, 5))
        val atomic = InjectingAtomicWrite { world.expense(bank, 100, day(2026, 10, 20)) }
        val service = serviceWith(atomic)

        val row = service.saveActual(world.target(bank), october, 9_500, world.today)

        assertTrue(atomic.injected)
        assertEquals(9_400L, row.bookAmount)
        assertEquals(100L, row.difference)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
    }
}
