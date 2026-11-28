package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.DomainException
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 每月對帳.md 調整紀錄 (the record and the status 已對帳 succeed together or not at all): a failed write of the record itself, and a failed
 * write of the status after the record write, for an account and for a card, each leave the data as before, and the retry works.
 * The month is 2026/10, today is 2026/11/05. 活存 (initial 10,000) has the actual amount 9,900 (difference -100); 玉山卡 (bound to 活存,
 * 結帳日 15, initial unpaid 0) has the actual amount 100 (difference 100).
 */
class ReconciliationFailedWriteTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)
    private val bank = world.current("活存", 10_000)
    private val yushan = world.card(bank, "玉山卡", closingDay = 15, initialUnpaid = 0)

    init {
        world.saveActual(bank, october, 9_900)
        world.saveActual(yushan, october, 100)
    }

    private fun failTheRecordWrite() {
        world.flakyTransactions.failNextSave = true
    }

    private fun failTheStatusWrite() {
        world.entryRepo.failOnSave = true
    }

    private fun assertTheFailureIsAFailureOfTheWriteAndNotARefusalOfARule(block: () -> Unit) {
        val failure = assertFailsWith<Throwable>(block = block)
        assertTrue(failure is IllegalStateException)
        assertTrue(failure !is DomainException)
    }

    private fun assertTheAccountIsAsBefore() {
        assertEquals(emptyList(), world.transactionRepo.getAll())
        assertEquals(10_000L, world.balances.balanceOf(bank.id))
        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertEquals(9_900L, row.actualAmount)
        assertNull(row.reconcileDate)
        assertEquals(-100L, row.difference)
    }

    private fun assertTheCardIsAsBefore() {
        assertEquals(emptyList(), world.transactionRepo.getAll())
        assertEquals(0L, world.unpaid.of(yushan.id, world.today).unpaid)
        assertEquals(10_000L, world.balances.balanceOf(bank.id))
        val row = world.rowOf(yushan, october)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertEquals(100L, row.actualAmount)
        assertNull(row.reconcileDate)
        assertEquals(100L, row.difference)
    }

    // ---- an account ----

    @Test
    fun aFailedWriteOfTheRecordOfTheAccountAdjustmentIsAFailureOfTheWriteAndLeavesTheAccountAsBefore() {
        failTheRecordWrite()

        assertTheFailureIsAFailureOfTheWriteAndNotARefusalOfARule { world.adjust(world.target(bank), october, -100) }

        assertTheAccountIsAsBefore()
    }

    @Test
    fun aFailedWriteOfTheStatusAfterTheRecordWriteOfTheAccountAdjustmentLeavesNoRecordAndTheAccountAsBefore() {
        failTheStatusWrite()

        assertTheFailureIsAFailureOfTheWriteAndNotARefusalOfARule { world.adjust(world.target(bank), october, -100) }

        world.entryRepo.failOnSave = false
        assertTheAccountIsAsBefore()
    }

    @Test
    fun theAccountAdjustmentAfterAFailedRecordWriteMakesTheExpenseOf100AndReconcilesOn2026_11_05() {
        failTheRecordWrite()
        assertTheFailureIsAFailureOfTheWriteAndNotARefusalOfARule { world.adjust(world.target(bank), october, -100) }

        world.adjust(world.target(bank), october, -100)

        val record = world.adjustmentRecords().single()
        assertEquals(TransactionType.EXPENSE, record.type)
        assertEquals(100L, record.amount)
        assertEquals(bank.id, record.accountId)
        assertNull(record.cardId)
        assertEquals(world.adjustmentCategory(CategoryType.EXPENSE).id, record.categoryId)
        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
        assertEquals(9_900L, world.balances.balanceOf(bank.id))
    }

    // ---- a card ----

    @Test
    fun aFailedWriteOfTheRecordOfTheCardAdjustmentIsAFailureOfTheWriteAndLeavesTheCardAsBefore() {
        failTheRecordWrite()

        assertTheFailureIsAFailureOfTheWriteAndNotARefusalOfARule { world.adjust(world.target(yushan), october, 100) }

        assertTheCardIsAsBefore()
    }

    @Test
    fun aFailedWriteOfTheStatusAfterTheRecordWriteOfTheCardAdjustmentLeavesNoRecordAndTheCardAsBefore() {
        failTheStatusWrite()

        assertTheFailureIsAFailureOfTheWriteAndNotARefusalOfARule { world.adjust(world.target(yushan), october, 100) }

        world.entryRepo.failOnSave = false
        assertTheCardIsAsBefore()
    }

    @Test
    fun theCardAdjustmentAfterAFailedRecordWriteMakesTheCardExpenseOf100AndReconcilesOn2026_11_05() {
        failTheRecordWrite()
        assertTheFailureIsAFailureOfTheWriteAndNotARefusalOfARule { world.adjust(world.target(yushan), october, 100) }

        world.adjust(world.target(yushan), october, 100)

        assertCardAdjustmentIsMadeAndReconciled()
    }

    @Test
    fun theCardAdjustmentAfterAFailedStatusWriteMakesTheCardExpenseOf100AndReconcilesOn2026_11_05() {
        failTheStatusWrite()
        assertTheFailureIsAFailureOfTheWriteAndNotARefusalOfARule { world.adjust(world.target(yushan), october, 100) }
        world.entryRepo.failOnSave = false

        world.adjust(world.target(yushan), october, 100)

        assertCardAdjustmentIsMadeAndReconciled()
    }

    private fun assertCardAdjustmentIsMadeAndReconciled() {
        val record = world.adjustmentRecords().single()
        assertEquals(TransactionType.EXPENSE, record.type)
        assertEquals(100L, record.amount)
        assertEquals(yushan.id, record.cardId)
        assertEquals(bank.id, record.accountId)
        assertEquals(world.adjustmentCategory(CategoryType.EXPENSE).id, record.categoryId)
        val row = world.rowOf(yushan, october)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
        assertEquals(100L, row.actualAmount)
        assertEquals(100L, world.unpaid.of(yushan.id, world.today).unpaid)
        assertEquals(10_000L, world.balances.balanceOf(bank.id))
    }

    @Test
    fun aFailedRecordWriteOfTheAccountLeavesTheCardAdjustmentOfTheSameMonthPossible() {
        failTheRecordWrite()
        assertTheFailureIsAFailureOfTheWriteAndNotARefusalOfARule { world.adjust(world.target(bank), october, -100) }

        world.adjust(world.target(yushan), october, 100)

        assertEquals(ReconciliationStatus.RECONCILED, world.status(yushan, october))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
    }
}
