package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.account.Account
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 每月對帳.md 紀錄變更與對帳狀態: the reset of the reconciled months of a run of generated records (a catch-up of a daily rule has no upper
 * bound) reads the record table once, whatever the number of records, because it runs inside the one unit of writes that holds the database lock.
 */
class ReconciliationResetReadsTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)
    private val bank = world.current("活存", 10_000)

    private class CountingRepository(private val inner: TransactionRepository) : TransactionRepository by inner {
        var reads = 0

        override fun getAll(): List<Transaction> {
            reads++
            return inner.getAll()
        }
    }

    private fun serviceOver(repository: TransactionRepository) = TransactionService(
        repository, world.accountRepo, world.categoryRepo, clock = { 5_000L }, stores = world.storeRepo, cards = world.cardRepo,
        payments = world.paymentRepo, pointsRecords = world.pointsRepo, reconciliation = world.tracker,
    )

    private fun draftsOf(account: Account, count: Int, amount: Long = 5, cardId: String? = null) = (1..count).map {
        TransactionDraft(
            TransactionType.EXPENSE, day(2026, 10, it), amount, account.id, categoryId = world.food.id, cardId = cardId,
        )
    }

    @Test
    fun theResetOfThirtyGeneratedRecordsReadsTheRecordTableOnce() {
        repeat(200) { world.expense(bank, 1, day(2026, 1, 1)) }
        val counting = CountingRepository(world.transactionRepo)
        val service = serviceOver(counting)
        val records = service.prepareRecurring(draftsOf(bank, 30))
        counting.reads = 0

        service.planReconciliationReset(records)()

        assertEquals(1, counting.reads, "full reads of the record table for ${records.size} generated records")
    }

    @Test
    fun theResetOfAGeneratedRunStillReturnsTheRewardAccountOfEachPostedCashRewardToNotReconciled() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        val service = serviceOver(world.transactionRepo)
        val records = service.prepareRecurring(draftsOf(bank, 3, amount = 1_000, cardId = card.id))
        records.forEach(world.transactionRepo::save)
        service.planRewards(records)()
        world.reconcile(rewardAccount, october)
        world.reconcile(card, october)
        world.reconcile(bank, october)

        service.planReconciliationReset(records)()

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(rewardAccount, october))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
        assertEquals(ReconciliationStatus.RECONCILED, world.status(bank, october))
    }
}
