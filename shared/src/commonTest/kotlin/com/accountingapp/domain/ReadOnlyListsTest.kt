package com.accountingapp.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

/** The read-only repositories over a list, which the month charts and the reconciliation use to calculate from records read once. */
class ReadOnlyListsTest {
    private val fx = ChartsFixture().also { it.addExampleTwo() }

    @Test
    fun theRecordListGivesTheRecordsOfTheListByIdAndAll() {
        val records = fx.transactionRepo.getAll()
        val list = ReadOnlyTransactionRepository(records.take(3))

        assertEquals(records.take(3), list.getAll())
        assertEquals(records.take(3), list.getAllWithItems())
        assertEquals(records[1], list.get(records[1].id))
        assertNull(list.get(records[4].id))
        assertNull(list.get("missing"))
    }

    @Test
    fun theRecordListCannotSaveOrDelete() {
        val records = fx.transactionRepo.getAll()
        val list = ReadOnlyTransactionRepository(records)

        assertFailsWith<UnsupportedOperationException> { list.save(records.first()) }
        assertFailsWith<UnsupportedOperationException> { list.delete(records.first().id) }
        assertEquals(records, fx.transactionRepo.getAll())
    }

    @Test
    fun thePaymentListGivesThePaymentsOfTheListByIdAllAndCard() {
        val paid = fx.paymentRepo.getAll()
        val list = ReadOnlyCardPaymentRepository(paid)

        assertEquals(1, paid.size)
        assertEquals(paid, list.getAll())
        assertEquals(paid.first(), list.get(paid.first().id))
        assertNull(list.get("missing"))
        assertEquals(paid, list.getOf(paid.first().cardId))
        assertEquals(emptyList(), list.getOf("other card"))
        assertEquals(emptyList(), ReadOnlyCardPaymentRepository(emptyList()).getAll())
    }

    @Test
    fun thePaymentListCannotSaveOrDelete() {
        val paid = fx.paymentRepo.getAll()
        val list = ReadOnlyCardPaymentRepository(paid)

        assertFailsWith<UnsupportedOperationException> { list.save(paid.first()) }
        assertFailsWith<UnsupportedOperationException> { list.delete(paid.first().id) }
        assertEquals(paid, fx.paymentRepo.getAll())
    }
}
