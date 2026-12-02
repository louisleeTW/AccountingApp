package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.DomainError
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.errorOf
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 每月對帳.md 調整紀錄 (a difference above 999,999,999 cannot be adjusted): the limit for a positive and a negative difference of an
 * account and of a card, and what stays after a refusal. The month is 2026/10, today is 2026/11/05.
 */
class ReconciliationLimitTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)

    // ---- exactly 999,999,999 ----

    @Test
    fun aPositiveDifferenceOf999999999OfAnAccountGivesTheIncomeAndReconcilesTheMonth() {
        val high = world.current("活存H", 0)
        world.saveActual(high, october, 999_999_999)

        val created = world.adjust(world.target(high), october, 999_999_999)

        assertEquals(TransactionType.INCOME, created.type)
        assertEquals(999_999_999L, created.amount)
        assertEquals(world.adjustmentCategory(CategoryType.INCOME).id, created.categoryId)
        assertEquals(day(2026, 10, 31), created.date)
        val row = world.rowOf(high, october)
        assertEquals(999_999_999L, row.bookAmount)
        assertEquals(0L, row.difference)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
    }

    @Test
    fun aNegativeDifferenceOfMinus999999999OfAnAccountGivesTheExpenseAndReconcilesTheMonth() {
        val low = world.current("活存L", 1)
        world.saveActual(low, october, -999_999_998)
        assertEquals(-999_999_999L, world.rowOf(low, october).difference)

        val created = world.adjust(world.target(low), october, -999_999_999)

        assertEquals(TransactionType.EXPENSE, created.type)
        assertEquals(999_999_999L, created.amount)
        assertEquals(world.adjustmentCategory(CategoryType.EXPENSE).id, created.categoryId)
        assertEquals(day(2026, 10, 31), created.date)
        assertEquals(low.id, created.accountId)
        val row = world.rowOf(low, october)
        assertEquals(-999_999_998L, row.bookAmount)
        assertEquals(0L, row.difference)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    @Test
    fun aPositiveDifferenceOf999999999OfACardGivesTheCardExpenseAndReconcilesTheMonth() {
        val bank = world.current("活存", 0)
        val card = world.card(bank, "卡H", closingDay = null, initialUnpaid = 0)
        world.saveActual(card, october, 999_999_999)

        val created = world.adjust(world.target(card), october, 999_999_999)

        assertEquals(TransactionType.EXPENSE, created.type)
        assertEquals(card.id, created.cardId)
        assertEquals(999_999_999L, created.amount)
        assertEquals(0L, world.rowOf(card, october).difference)
        assertEquals(ReconciliationStatus.RECONCILED, world.status(card, october))
    }

    @Test
    fun aNegativeDifferenceOfMinus999999999OfACardGivesTheCardRefundAndReconcilesTheMonth() {
        val bank = world.current("活存", 0)
        val card = world.card(bank, "卡L", closingDay = null, initialUnpaid = 1)
        world.saveActual(card, october, -999_999_998)

        val created = world.adjust(world.target(card), october, -999_999_999)

        assertEquals(TransactionType.INCOME, created.type)
        assertEquals(card.id, created.cardId)
        assertEquals(999_999_999L, created.amount)
        assertEquals(0L, world.rowOf(card, october).difference)
        assertEquals(ReconciliationStatus.RECONCILED, world.status(card, october))
    }

    // ---- 1,000,000,000 ----

    private val bankNegativeOver: Account = world.current("活存Q", 1)
    private val bankPositiveOver: Account = world.current("活存P", -1)
    private val cathay: Card = world.card(bankNegativeOver, "國泰卡", closingDay = null, initialUnpaid = 1)

    private fun saveTheThreeActualAmounts() {
        world.saveActual(bankPositiveOver, october, 999_999_999)
        world.saveActual(bankNegativeOver, october, -999_999_999)
        world.saveActual(cathay, october, -999_999_999)
    }

    @Test
    fun theDifferencesOfTheThreeObjectsAre1000000000AndMinus1000000000() {
        saveTheThreeActualAmounts()

        assertEquals(1_000_000_000L, world.rowOf(bankPositiveOver, october).difference)
        assertEquals(-1_000_000_000L, world.rowOf(bankNegativeOver, october).difference)
        assertEquals(-1_000_000_000L, world.rowOf(cathay, october).difference)
    }

    @Test
    fun anAdjustmentOfADifferenceOfMinus1000000000OfAnAccountIsRefusedAsTooLarge() {
        saveTheThreeActualAmounts()

        assertEquals(DomainError.ReconciliationDifferenceTooLarge, errorOf { world.adjust(world.target(bankNegativeOver), october, -1_000_000_000) })
    }

    @Test
    fun anAdjustmentOfADifferenceOfMinus1000000000OfACardIsRefusedAsTooLarge() {
        saveTheThreeActualAmounts()

        assertEquals(DomainError.ReconciliationDifferenceTooLarge, errorOf { world.adjust(world.target(cathay), october, -1_000_000_000) })
    }

    @Test
    fun anAdjustmentOfADifferenceOf1000000000OfACardIsRefusedAsTooLarge() {
        val card = world.card(bankNegativeOver, "卡P", closingDay = null, initialUnpaid = 0)
        world.cardRefund(card, 1, day(2026, 10, 3))
        world.saveActual(card, october, 999_999_999)
        assertEquals(1_000_000_000L, world.rowOf(card, october).difference)

        assertEquals(DomainError.ReconciliationDifferenceTooLarge, errorOf { world.adjust(world.target(card), october, 1_000_000_000) })
        assertEquals(emptyList(), world.adjustmentRecords())
    }

    @Test
    fun afterTheRefusalAsTooLargeNoRecordExistsAndTheThreeObjectsStayNotReconciledWithTheirActualAmount() {
        saveTheThreeActualAmounts()

        listOf(world.target(bankPositiveOver) to 1_000_000_000L, world.target(bankNegativeOver) to -1_000_000_000L, world.target(cathay) to -1_000_000_000L)
            .forEach { (target, expected) ->
                assertEquals(DomainError.ReconciliationDifferenceTooLarge, errorOf { world.adjust(target, october, expected) })
            }

        assertEquals(emptyList(), world.transactionRepo.getAll())
        assertEquals(emptyList(), world.adjustmentRecords())
        listOf(bankPositiveOver to 999_999_999L, bankNegativeOver to -999_999_999L).forEach { (account, actual) ->
            val row = world.rowOf(account, october)
            assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
            assertEquals(actual, row.actualAmount)
            assertNull(row.reconcileDate)
        }
        val cardRow = world.rowOf(cathay, october)
        assertEquals(ReconciliationStatus.UNRECONCILED, cardRow.status)
        assertEquals(-999_999_999L, cardRow.actualAmount)
        assertNull(cardRow.reconcileDate)
    }
}
