package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 每月對帳.md 計算範例: the month 2026/10, today 2026/11/05, 活存 (initial 10,000), 玉山卡 (bound to 活存, closing day 15, initial unpaid 0),
 * and 國泰卡 (no closing day, initial unpaid 1,000), with the nine records of the table. 國泰卡 is bound to 活存 too: a card record
 * changes no balance, so the example does not name the account.
 */
class ReconciliationExampleTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)
    private val bank: Account = world.current("活存", 10_000)
    private val yushan: Card = world.card(bank, "玉山卡", closingDay = 15, initialUnpaid = 0)
    private val cathay: Card = world.card(bank, "國泰卡", closingDay = null, initialUnpaid = 1_000)

    private val record1 = world.income(bank, 3_000, day(2026, 9, 20))
    private val record2 = world.expense(bank, 500, day(2026, 10, 5))
    private val record3 = world.cardExpense(yushan, 2_000, day(2026, 9, 20))
    private val record4 = world.cardExpense(yushan, 1_200, day(2026, 10, 12))
    private val record5 = world.cardExpense(yushan, 400, day(2026, 10, 16))
    private val record6 = world.pay(yushan, 800, day(2026, 10, 20), bank)
    private val record7 = world.cardExpense(cathay, 500, day(2026, 10, 8))
    private val record8 = world.cardRefund(cathay, 200, day(2026, 10, 25))
    private val record9 = world.expense(bank, 300, day(2026, 11, 2))

    // ---- the three book amounts ----

    @Test
    fun theBookAmountOfTheAccountIs11700AtTheComparisonDate2026_10_31() {
        val row = world.rowOf(bank, october)

        assertEquals(day(2026, 10, 31), row.compareDate)
        assertEquals(10_000L + 3_000 - 500 - 800, row.bookAmount)
        assertEquals(11_700L, row.bookAmount)
    }

    @Test
    fun theBookAmountOfYushanIs3200AtTheStatementDate2026_10_15() {
        val row = world.rowOf(yushan, october)

        assertEquals(day(2026, 10, 15), row.compareDate)
        assertEquals(0L + 2_000 + 1_200, row.bookAmount)
        assertEquals(3_200L, row.bookAmount)
    }

    @Test
    fun theBookAmountOfCathayIs1300AtTheLastDayOfTheMonthBecauseItHasNoClosingDay() {
        val row = world.rowOf(cathay, october)

        assertEquals(day(2026, 10, 31), row.compareDate)
        assertEquals(1_000L + 500 - 200, row.bookAmount)
        assertEquals(1_300L, row.bookAmount)
    }

    @Test
    fun beforeAnyActualAmountEveryObjectIsNotReconciledWithNoDifference() {
        val rows = world.rows(october)

        assertEquals(listOf("活存", "國泰卡", "玉山卡"), rows.map { it.name })
        assertEquals(listOf(ReconciliationStatus.UNRECONCILED), rows.map { it.status }.distinct())
        assertEquals(listOf<Long?>(null, null, null), rows.map { it.actualAmount })
        assertEquals(listOf<Long?>(null, null, null), rows.map { it.difference })
        assertEquals(listOf(null, null, null), rows.map { it.reconcileDate })
    }

    // ---- row 活存 ----

    @Test
    fun theAccountWithActual11600HasTheDifferenceMinus100AndStaysNotReconciled() {
        world.saveActual(bank, october, 11_600)

        val row = world.rowOf(bank, october)
        assertEquals(11_600L, row.actualAmount)
        assertEquals(-100L, row.difference)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertNull(row.reconcileDate)
    }

    @Test
    fun theAdjustmentOfTheAccountIsAnExpenseOf100InTheCategoryAdjustmentDated2026_10_31() {
        world.saveActual(bank, october, 11_600)

        val created = world.adjust(world.target(bank), october, -100)

        assertEquals(TransactionType.EXPENSE, created.type)
        assertEquals(100L, created.amount)
        assertEquals(world.adjustmentCategory(CategoryType.EXPENSE).id, created.categoryId)
        assertEquals(day(2026, 10, 31), created.date)
        assertEquals(bank.id, created.accountId)
        assertNull(created.cardId)
    }

    @Test
    fun afterTheAdjustmentTheAccountBookIs11600TheDifferenceIs0AndItIsReconciledOn2026_11_05() {
        world.saveActual(bank, october, 11_600)

        world.adjust(world.target(bank), october, -100)

        val row = world.rowOf(bank, october)
        assertEquals(11_600L, row.bookAmount)
        assertEquals(0L, row.difference)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
        assertEquals(11_600L, row.actualAmount)
    }

    // ---- row 玉山卡 ----

    @Test
    fun yushanWithActual3300HasTheDifference100AndStaysNotReconciled() {
        world.saveActual(yushan, october, 3_300)

        val row = world.rowOf(yushan, october)
        assertEquals(100L, row.difference)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
    }

    @Test
    fun theAdjustmentOfYushanIsACardExpenseOf100InTheCategoryAdjustmentDated2026_10_15WithNoReward() {
        world.saveActual(yushan, october, 3_300)

        val created = world.adjust(world.target(yushan), october, 100)

        assertEquals(TransactionType.EXPENSE, created.type)
        assertEquals(yushan.id, created.cardId)
        assertEquals(100L, created.amount)
        assertEquals(world.adjustmentCategory(CategoryType.EXPENSE).id, created.categoryId)
        assertEquals(day(2026, 10, 15), created.date)
        assertEquals(0L, created.reward)
    }

    @Test
    fun afterTheAdjustmentYushanBookIs3300TheDifferenceIs0AndItIsReconciled() {
        world.saveActual(yushan, october, 3_300)

        world.adjust(world.target(yushan), october, 100)

        val row = world.rowOf(yushan, october)
        assertEquals(3_300L, row.bookAmount)
        assertEquals(0L, row.difference)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    // ---- row 國泰卡 ----

    @Test
    fun cathayWithActual1300SavesTheActualAmountAndIsReconciledAtOnce() {
        world.saveActual(cathay, october, 1_300)

        val row = world.rowOf(cathay, october)
        assertEquals(1_300L, row.actualAmount)
        assertEquals(0L, row.difference)
        assertEquals(ReconciliationStatus.RECONCILED, row.status)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    // ---- 之後的操作 ----

    private fun reconcileTheThreeObjects() {
        world.saveActual(bank, october, 11_600)
        world.adjust(world.target(bank), october, -100)
        world.saveActual(yushan, october, 3_300)
        world.adjust(world.target(yushan), october, 100)
        world.saveActual(cathay, october, 1_300)
    }

    @Test
    fun anEditOfRecord2To600ReturnsTheAccountToNotReconciledAndKeepsTheActualAmountAndTheDate() {
        reconcileTheThreeObjects()

        world.transactions.edit(record2.id, world.draftOf(record2).copy(amount = 600))

        val row = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.UNRECONCILED, row.status)
        assertEquals(11_600L, row.actualAmount)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    @Test
    fun afterTheEditOfRecord2TheAccountBookIs11500AndTheDifferenceIs100() {
        reconcileTheThreeObjects()

        world.transactions.edit(record2.id, world.draftOf(record2).copy(amount = 600))

        val row = world.rowOf(bank, october)
        assertEquals(10_000L + 3_000 - 600 - 800 - 100, row.bookAmount)
        assertEquals(11_500L, row.bookAmount)
        assertEquals(100L, row.difference)
    }

    @Test
    fun theEditOfRecord2LeavesTheTwoCardsReconciled() {
        reconcileTheThreeObjects()

        world.transactions.edit(record2.id, world.draftOf(record2).copy(amount = 600))

        assertEquals(ReconciliationStatus.RECONCILED, world.status(yushan, october))
        assertEquals(ReconciliationStatus.RECONCILED, world.status(cathay, october))
    }

    @Test
    fun aCardExpenseOf2026_10_18OnYushanReturnsYushanToNotReconciled() {
        reconcileTheThreeObjects()

        world.cardExpense(yushan, 700, day(2026, 10, 18))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(yushan, october))
    }

    @Test
    fun theCardExpenseOf2026_10_18LeavesTheYushanBookAt3300BecauseItIsAfterTheStatementDate() {
        reconcileTheThreeObjects()

        world.cardExpense(yushan, 700, day(2026, 10, 18))

        val row = world.rowOf(yushan, october)
        assertEquals(3_300L, row.bookAmount)
        assertEquals(3_300L, row.actualAmount)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    @Test
    fun theCardExpenseOf2026_10_18LeavesTheAccountReconciledBecauseACardRecordChangesNoBalance() {
        reconcileTheThreeObjects()

        world.cardExpense(yushan, 700, day(2026, 10, 18))

        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
        assertEquals(11_600L, world.rowOf(bank, october).bookAmount)
    }

    // ---- the records after the two adjustments ----

    @Test
    fun cathayGetsNoAdjustmentRecordAndTheTwoAdjustmentRecordsAreOnTheBankAndYushan() {
        reconcileTheThreeObjects()

        assertEquals(listOf(bank.id to null, bank.id to yushan.id), world.adjustmentRecords().map { it.accountId to it.cardId })
        assertTrue(world.adjustmentRecords().none { it.cardId == cathay.id })
    }

    @Test
    fun theExampleEndsWith10TransactionsAndOneCardPayment() {
        reconcileTheThreeObjects()

        // Records 1 to 5 and 7 to 9 plus the two adjustment records are 10 transactions; record 6 is the payment of 玉山卡 (信用卡.md 繳款), held apart from the transactions.
        assertEquals(10, world.transactionRepo.getAll().size)
        assertEquals(listOf(record6.id), world.paymentRepo.getAll().map { it.id })
        assertEquals(1, world.paymentRepo.getAll().size)
        assertEquals(2, world.adjustmentRecords().size)
    }

    @Test
    fun noAdjustmentRecordExistsBeforeTheUserCreatesOne() {
        assertEquals(emptyList(), world.adjustmentRecords())
    }
}
