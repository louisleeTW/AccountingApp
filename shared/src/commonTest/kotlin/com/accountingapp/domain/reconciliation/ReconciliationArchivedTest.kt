package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.errorOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 每月對帳.md 對帳對象與月份 (an archived object is refused for every action and keeps its data) and the order of the checks of a call: the
 * archived check comes before the checks of the call. The month is 2026/10, today is 2026/11/05.
 */
class ReconciliationArchivedTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)
    private val bank = world.current("活存", 1_000)

    // ---- the data of an archived object does not change ----

    private fun archivedCashWithActual90() = world.cash("現金", 100).also {
        world.saveActual(it, october, 90)
        world.archive(it)
    }

    private fun archivedCardReconciledWithActual0() = world.card(bank, "舊卡", closingDay = null, initialUnpaid = 0).also {
        world.saveActual(it, october, 0)
        world.archive(it)
    }

    @Test
    fun saveAdjustAndCancelOnArchivedObjectsAreRefusedWithTheArchivedRefusal() {
        val cash = archivedCashWithActual90()
        val oldCard = archivedCardReconciledWithActual0()

        assertEquals(DomainError.AccountArchived, errorOf { world.saveActual(cash, october, 95) })
        assertEquals(DomainError.CardArchived, errorOf { world.saveActual(oldCard, october, 5) })
        assertEquals(DomainError.AccountArchived, errorOf { world.adjust(world.target(cash), october, -10) })
        assertEquals(DomainError.CardArchived, errorOf { world.cancel(world.target(oldCard), october) })
    }

    @Test
    fun anArchivedAccountKeepsItsActualAmountItsStatusAndNoReconcileDateAfterTheRefusedActions() {
        val cash = archivedCashWithActual90()

        errorOf { world.saveActual(cash, october, 95) }
        errorOf { world.adjust(world.target(cash), october, -10) }
        errorOf { world.cancel(world.target(cash), october) }

        val row = world.rowOf(cash, october)
        assertEquals(90L, row.actualAmount)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertNull(row.reconcileDate)
        assertEquals(-10L, row.difference)
    }

    @Test
    fun anArchivedCardKeepsItsActualAmountItsReconciledStatusAndItsDateAfterTheRefusedActions() {
        val oldCard = archivedCardReconciledWithActual0()

        errorOf { world.saveActual(oldCard, october, 5) }
        errorOf { world.adjust(world.target(oldCard), october, 5) }
        errorOf { world.cancel(world.target(oldCard), october) }

        val row = world.rowOf(oldCard, october)
        assertEquals(0L, row.actualAmount)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    @Test
    fun theRefusedActionsOnArchivedObjectsMakeNoRecord() {
        val cash = archivedCashWithActual90()
        val oldCard = archivedCardReconciledWithActual0()
        val recordsBefore = world.transactionRepo.getAll()

        errorOf { world.adjust(world.target(cash), october, -10) }
        errorOf { world.adjust(world.target(oldCard), october, 5) }
        errorOf { world.saveActual(cash, october, 95) }
        errorOf { world.cancel(world.target(oldCard), october) }

        assertEquals(recordsBefore, world.transactionRepo.getAll())
        assertEquals(emptyList(), world.adjustmentRecords())
    }

    // ---- the archived check comes before the other refusals of a call ----

    private fun archivedCashWithNoDifferenceAndNotReconciled() = world.cash("現金A", 100).also {
        world.saveActual(it, october, 100)
        world.cancel(world.target(it), october)
        world.archive(it)
    }

    private fun archivedCardWithNoDifferenceAndNotReconciled() = world.card(bank, "舊卡A", closingDay = null, initialUnpaid = 0).also {
        world.saveActual(it, october, 0)
        world.cancel(world.target(it), october)
        world.archive(it)
    }

    @Test
    fun theArchivedCheckComesBeforeTheNoDifferenceRefusalOfAnAccountAdjustment() {
        val cash = archivedCashWithNoDifferenceAndNotReconciled()
        assertEquals(0L, world.rowOf(cash, october).difference)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(cash, october))

        assertEquals(DomainError.AccountArchived, errorOf { world.adjust(world.target(cash), october, 0) })
    }

    @Test
    fun theArchivedCheckComesBeforeTheNotReconciledRefusalOfAnAccountCancel() {
        val cash = archivedCashWithNoDifferenceAndNotReconciled()

        assertEquals(DomainError.AccountArchived, errorOf { world.cancel(world.target(cash), october) })
    }

    @Test
    fun theArchivedCheckComesBeforeTheNoDifferenceRefusalOfACardAdjustment() {
        val oldCard = archivedCardWithNoDifferenceAndNotReconciled()
        assertEquals(0L, world.rowOf(oldCard, october).difference)

        assertEquals(DomainError.CardArchived, errorOf { world.adjust(world.target(oldCard), october, 0) })
    }

    @Test
    fun theArchivedCheckComesBeforeTheNotReconciledRefusalOfACardCancel() {
        val oldCard = archivedCardWithNoDifferenceAndNotReconciled()

        assertEquals(DomainError.CardArchived, errorOf { world.cancel(world.target(oldCard), october) })
    }

    @Test
    fun theArchivedCheckComesBeforeTheNotReconciledRefusalOfACancelOfAMonthThatNeverHadAStatus() {
        val cash = world.cash("現金B", 100)
        val oldCard = world.card(bank, "舊卡B", closingDay = null)
        world.archive(cash)
        world.archive(oldCard)

        assertEquals(DomainError.AccountArchived, errorOf { world.cancel(world.target(cash), october) })
        assertEquals(DomainError.CardArchived, errorOf { world.cancel(world.target(oldCard), october) })
    }

    @Test
    fun theNotReconciledRefusalOfACancelStillAppliesToAnActiveObjectThatIsNotReconciled() {
        val cash = world.cash("現金C", 100)
        world.saveActual(cash, october, 100)
        world.cancel(world.target(cash), october)

        assertEquals(DomainError.ReconciliationNotReconciled, errorOf { world.cancel(world.target(cash), october) })
    }
}
