package com.accountingapp.domain.reconciliation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.card.CardPaymentDraft
import com.accountingapp.domain.points.PointsRecordType
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/**
 * 每月對帳.md 紀錄變更與對帳狀態 and 狀態: the table of the records and the objects that they affect, the edit that checks the month and the
 * object before and after, the calendar month of a card, the failed save, and a record that a recurring rule generates.
 */
class ReconciliationRecordChangeTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)
    private val november = month(2026, 11)
    private val bank = world.current("活存", 10_000)
    private val cash = world.cash("現金", 2_000)
    private val third = world.cash("第三帳戶", 300)

    private fun reconciledOctober(vararg accounts: Account) = accounts.forEach { world.reconcile(it, october) }

    private fun isReconciled(account: Account, month: YearMonth = october) =
        world.status(account, month) == ReconciliationStatus.RECONCILED

    // ---- 帳戶扣款的收入或支出: the account of the record ----

    @Test
    fun anAddedIncomeOfAnAccountInAReconciledMonthReturnsThatAccountAndMonthToNotReconciled() {
        reconciledOctober(bank, cash)

        world.income(bank, 100, day(2026, 10, 10))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
        assertTrue(isReconciled(cash))
    }

    @Test
    fun anAddedExpenseOfAnAccountInAReconciledMonthReturnsThatAccountAndMonthToNotReconciled() {
        reconciledOctober(bank, cash)

        world.expense(bank, 100, day(2026, 10, 1))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
        assertTrue(isReconciled(cash))
    }

    @Test
    fun theFirstDayAndTheLastDayOfTheMonthBelongToTheMonth() {
        reconciledOctober(bank)
        world.income(bank, 1, day(2026, 10, 1))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))

        world.reconcile(bank, october)
        world.income(bank, 1, day(2026, 10, 31))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
    }

    @Test
    fun anEditedRecordOfAnAccountInAReconciledMonthReturnsThatMonthToNotReconciled() {
        val record = world.income(bank, 100, day(2026, 10, 10))
        reconciledOctober(bank)

        world.transactions.edit(record.id, world.draftOf(record).copy(amount = 150))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
    }

    @Test
    fun aDeletedRecordOfAnAccountInAReconciledMonthReturnsThatMonthToNotReconciled() {
        val record = world.expense(bank, 100, day(2026, 10, 10))
        reconciledOctober(bank)

        world.transactions.delete(record.id)

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
    }

    @Test
    fun theActualAmountAndTheDateStayAfterARecordChange() {
        reconciledOctober(bank)

        world.income(bank, 100, day(2026, 10, 10))

        val row = world.rowOf(bank, october)
        assertEquals(10_000L, row.actualAmount)
        assertEquals(day(2026, 11, 5), row.reconcileDate)
    }

    @Test
    fun aRecordInAnotherMonthLeavesTheReconciledMonthAlone() {
        reconciledOctober(bank)

        world.income(bank, 100, day(2026, 9, 30))
        world.income(bank, 100, day(2026, 11, 1))

        assertTrue(isReconciled(bank))
    }

    @Test
    fun aRecordOfAnotherAccountLeavesTheReconciledAccountAlone() {
        reconciledOctober(bank)

        world.income(cash, 100, day(2026, 10, 10))

        assertTrue(isReconciled(bank))
    }

    @Test
    fun aRecordThatChangesAMonthThatIsNotReconciledCreatesNoStatus() {
        world.income(bank, 100, day(2026, 10, 10))

        assertEquals(emptyList(), world.entryStore.getAll())
    }

    // ---- 刷卡的支出或刷退: the card, and the reward account of a cash reward ----

    @Test
    fun aCardExpenseReturnsTheCardOfTheMonthToNotReconciledAndLeavesTheBoundAccountAlone() {
        val card = world.card(bank, "卡A", closingDay = null)
        reconciledOctober(bank)
        world.reconcile(card, october)

        world.cardExpense(card, 500, day(2026, 10, 10))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
        assertTrue(isReconciled(bank))
    }

    @Test
    fun aCardRefundReturnsTheCardOfTheMonthToNotReconciled() {
        val card = world.card(bank, "卡A", closingDay = null)
        world.reconcile(card, october)

        world.cardRefund(card, 500, day(2026, 10, 10))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
    }

    @Test
    fun anEditAndADeleteOfACardRecordReturnTheCardOfTheMonthToNotReconciled() {
        val card = world.card(bank, "卡A", closingDay = null)
        val record = world.cardExpense(card, 500, day(2026, 10, 10))
        world.reconcile(card, october)

        world.transactions.edit(record.id, world.draftOf(record).copy(amount = 600))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))

        world.reconcile(card, october)
        world.transactions.delete(record.id)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
    }

    @Test
    fun aCardOtherThanTheOneOfTheRecordIsLeftAlone() {
        val cardA = world.card(bank, "卡A", closingDay = null)
        val cardB = world.card(bank, "卡B", closingDay = null)
        world.reconcile(cardA, october)
        world.reconcile(cardB, october)

        world.cardExpense(cardA, 500, day(2026, 10, 10))

        assertTrue(world.status(cardB, october) == ReconciliationStatus.RECONCILED)
    }

    @Test
    fun aCashRewardAlsoReturnsTheRewardAccountToNotReconciled() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        reconciledOctober(bank, rewardAccount)
        world.reconcile(card, october)

        world.cardExpense(card, 1_000, day(2026, 10, 10))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(rewardAccount, october))
        assertTrue(isReconciled(bank))
    }

    @Test
    fun theEditAndTheDeleteOfACardExpenseWithACashRewardReturnTheRewardAccountToNotReconciled() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        val record = world.cardExpense(card, 1_000, day(2026, 10, 10))
        world.reconcile(rewardAccount, october)

        world.transactions.edit(record.id, world.draftOf(record).copy(amount = 2_000))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(rewardAccount, october))

        world.reconcile(rewardAccount, october)
        world.transactions.delete(record.id)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(rewardAccount, october))
    }

    @Test
    fun aCardExpenseWithoutARewardLeavesTheRewardAccountAlone() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        world.reconcile(rewardAccount, october)

        world.cardRefund(card, 1_000, day(2026, 10, 10))

        assertTrue(isReconciled(rewardAccount))
    }

    @Test
    fun aPointsRewardAffectsNoAccount() {
        val pointsAccount = world.points("點數")
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = pointsAccount)
        reconciledOctober(bank, cash)
        world.reconcile(card, october)

        world.cardExpense(card, 1_000, day(2026, 10, 10))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
        assertTrue(isReconciled(bank))
        assertTrue(isReconciled(cash))
        assertEquals(setOf(world.target(bank), world.target(cash), world.target(card)), world.entryStore.getAll().map { it.key.target }.toSet())
    }

    // ---- 轉帳: the source and the target ----

    @Test
    fun aTransferReturnsTheSourceAndTheTargetOfTheMonthToNotReconciledAndLeavesAThirdAccountAlone() {
        reconciledOctober(bank, cash, third)

        world.transfer(bank, cash, 500, day(2026, 10, 10))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(cash, october))
        assertTrue(isReconciled(third))
    }

    @Test
    fun anEditAndADeleteOfATransferReturnBothAccountsToNotReconciled() {
        val record = world.transfer(bank, cash, 500, day(2026, 10, 10), fee = 10)
        reconciledOctober(bank, cash)

        world.transactions.edit(record.id, world.draftOf(record).copy(amount = 700))
        assertEquals(listOf(false, false), listOf(isReconciled(bank), isReconciled(cash)))

        reconciledOctober(bank, cash)
        world.transactions.delete(record.id)
        assertEquals(listOf(false, false), listOf(isReconciled(bank), isReconciled(cash)))
    }

    @Test
    fun aTransferBetweenTwoMonthsOfStatusOnlyReturnsTheMonthOfItsDate() {
        reconciledOctober(bank, cash)
        world.reconcile(bank, november)
        world.reconcile(cash, november)

        world.transfer(bank, cash, 500, day(2026, 10, 10))

        assertEquals(listOf(false, false, true, true), listOf(isReconciled(bank), isReconciled(cash), isReconciled(bank, november), isReconciled(cash, november)))
    }

    // ---- 信用卡繳款: the card and the deduct account ----

    @Test
    fun aPaymentReturnsTheCardAndTheDeductAccountOfTheMonthToNotReconciled() {
        val card = world.card(bank, "卡A", closingDay = null)
        reconciledOctober(bank, cash)
        world.reconcile(card, october)

        world.pay(card, 500, day(2026, 10, 10), bank)

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
        assertTrue(isReconciled(cash))
    }

    @Test
    fun aPaymentFromAnAccountThatIsNotTheBoundAccountAffectsTheDeductAccountOnly() {
        val card = world.card(bank, "卡A", closingDay = null)
        reconciledOctober(bank, cash)

        world.pay(card, 500, day(2026, 10, 10), cash)

        assertTrue(isReconciled(bank))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(cash, october))
    }

    @Test
    fun anEditAndADeleteOfAPaymentReturnTheCardAndTheDeductAccountToNotReconciled() {
        val card = world.card(bank, "卡A", closingDay = null)
        val payment = world.pay(card, 500, day(2026, 10, 10), bank)
        reconciledOctober(bank)
        world.reconcile(card, october)

        world.payments.edit(payment.id, CardPaymentDraft(600, day(2026, 10, 10), bank.id))
        assertEquals(listOf(false, false), listOf(isReconciled(bank), world.status(card, october) == ReconciliationStatus.RECONCILED))

        reconciledOctober(bank)
        world.reconcile(card, october)
        world.payments.delete(payment.id)
        assertEquals(listOf(false, false), listOf(isReconciled(bank), world.status(card, october) == ReconciliationStatus.RECONCILED))
    }

    @Test
    fun anEditOfAPaymentChecksTheMonthAndTheDeductAccountBeforeAndAfter() {
        val card = world.card(bank, "卡A", closingDay = null)
        val payment = world.pay(card, 500, day(2026, 10, 10), bank)
        reconciledOctober(bank, cash)
        world.reconcile(bank, november)
        world.reconcile(cash, november)

        world.payments.edit(payment.id, CardPaymentDraft(500, day(2026, 11, 2), cash.id))

        assertEquals(
            listOf(false, true, true, false),
            listOf(isReconciled(bank), isReconciled(cash), isReconciled(bank, november), isReconciled(cash, november)),
        )
    }

    // ---- 點數帳戶的紀錄: none ----

    @Test
    fun aPointsRecordAffectsNoObject() {
        val pointsAccount = world.points("點數")
        reconciledOctober(bank)

        val added = world.pointsService.add(pointsAccount.id, PointsRecordType.INCREASE, 100, day(2026, 10, 10))
        world.pointsService.update(pointsAccount.id, added.id, 200, day(2026, 10, 11))
        world.pointsService.delete(pointsAccount.id, added.id)

        assertTrue(isReconciled(bank))
        assertEquals(1, world.entryStore.getAll().size)
    }

    // ---- 修改: the month and the object before and after ----

    @Test
    fun anEditThatMovesARecordToAnotherMonthReturnsTheMonthBeforeAndTheMonthAfterToNotReconciled() {
        val record = world.income(bank, 100, day(2026, 10, 10))
        world.reconcile(bank, october)
        world.reconcile(bank, november)

        world.transactions.edit(record.id, world.draftOf(record).copy(date = day(2026, 11, 3)))

        assertEquals(listOf(false, false), listOf(isReconciled(bank), isReconciled(bank, november)))
    }

    @Test
    fun anEditThatMovesARecordFromAReconciledMonthToAMonthThatIsNotReconciledReturnsTheFirstMonthToNotReconciled() {
        val record = world.income(bank, 100, day(2026, 10, 10))
        world.reconcile(bank, october)

        world.transactions.edit(record.id, world.draftOf(record).copy(date = day(2026, 11, 3)))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
        assertEquals(emptyList(), world.entryStore.getAll().filter { it.key.month == november })
    }

    @Test
    fun anEditThatMovesARecordFromAnUnreconciledMonthToAReconciledMonthReturnsTheSecondMonthToNotReconciled() {
        val record = world.income(bank, 100, day(2026, 9, 10))
        world.reconcile(bank, october)

        world.transactions.edit(record.id, world.draftOf(record).copy(date = day(2026, 10, 3)))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
    }

    @Test
    fun anEditThatMovesARecordToAnotherAccountReturnsTheAccountBeforeAndTheAccountAfterToNotReconciled() {
        val record = world.income(bank, 100, day(2026, 10, 10))
        reconciledOctober(bank, cash, third)

        world.transactions.edit(record.id, world.draftOf(record).copy(accountId = cash.id))

        assertEquals(listOf(false, false, true), listOf(isReconciled(bank), isReconciled(cash), isReconciled(third)))
    }

    @Test
    fun anEditThatMovesACardRecordToAnotherCardReturnsBothCardsToNotReconciled() {
        val cardA = world.card(bank, "卡A", closingDay = null)
        val cardB = world.card(bank, "卡B", closingDay = null)
        val record = world.cardExpense(cardA, 500, day(2026, 10, 10))
        world.reconcile(cardA, october)
        world.reconcile(cardB, october)

        world.transactions.edit(record.id, world.draftOf(record).copy(cardId = cardB.id))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(cardA, october))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(cardB, october))
    }

    @Test
    fun anEditThatTakesAnExpenseOffACardReturnsTheCardOfTheMonthBeforeAndTheAccountAfter() {
        val card = world.card(bank, "卡A", closingDay = null)
        val record = world.cardExpense(card, 500, day(2026, 10, 10))
        world.reconcile(card, october)
        world.reconcile(bank, october)

        world.transactions.edit(record.id, world.draftOf(record).copy(cardId = null))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
    }

    @Test
    fun aCardMovesTheCashRewardAccountOfTheEditToo() {
        val rewardA = world.cash("回饋甲", 0)
        val rewardB = world.cash("回饋乙", 0)
        val cardA = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardA)
        val cardB = world.card(bank, "卡B", closingDay = null, rewardRate = "2", rewardAccount = rewardB)
        val record = world.cardExpense(cardA, 1_000, day(2026, 10, 10))
        reconciledOctober(rewardA, rewardB)

        world.transactions.edit(record.id, world.draftOf(record).copy(cardId = cardB.id))

        assertEquals(listOf(false, false), listOf(isReconciled(rewardA), isReconciled(rewardB)))
    }

    // ---- 信用卡以日曆月份判斷 ----

    @Test
    fun aCardUsesTheCalendarMonthOfTheRecordDateNotThePeriodOfTheClosingDay() {
        val card = world.card(bank, "卡A", closingDay = 15)
        world.reconcile(card, october)
        world.reconcile(card, november)

        world.cardExpense(card, 500, day(2026, 10, 20))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
        assertEquals(ReconciliationStatus.RECONCILED, world.status(card, november))
    }

    @Test
    fun aCardRecordOnTheClosingDayBelongsToTheCalendarMonthOfThatDay() {
        val card = world.card(bank, "卡A", closingDay = 15)
        world.reconcile(card, october)
        world.reconcile(card, november)

        world.cardExpense(card, 500, day(2026, 11, 1))

        assertEquals(ReconciliationStatus.RECONCILED, world.status(card, october))
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, november))
    }

    // ---- 儲存失敗時狀態不變 ----

    @Test
    fun aRefusedSaveKeepsTheStatusAndTheRecords() {
        reconciledOctober(bank)

        assertFailsWith<DomainException> {
            world.transactions.add(TransactionDraft(TransactionType.INCOME, day(2026, 10, 10), 0, bank.id, categoryId = world.salary.id))
        }

        assertTrue(isReconciled(bank))
        assertEquals(emptyList(), world.transactionRepo.getAll())
    }

    @Test
    fun aFailedWriteOfTheStatusAlsoRollsBackTheRecordSoTheMonthStaysReconciledWithNoNewRecord() {
        reconciledOctober(bank)
        world.entryRepo.failOnSave = true

        assertFailsWith<IllegalStateException> { world.income(bank, 100, day(2026, 10, 10)) }

        world.entryRepo.failOnSave = false
        assertEquals(emptyList(), world.transactionRepo.getAll())
        assertTrue(isReconciled(bank))
    }

    @Test
    fun aFailedWriteOfTheStatusRollsBackTheEditAndTheDeleteOfARecord() {
        val record = world.income(bank, 100, day(2026, 10, 10))
        reconciledOctober(bank)
        world.entryRepo.failOnSave = true

        assertFailsWith<IllegalStateException> { world.transactions.edit(record.id, world.draftOf(record).copy(amount = 999)) }
        assertFailsWith<IllegalStateException> { world.transactions.delete(record.id) }

        world.entryRepo.failOnSave = false
        assertEquals(100L, world.transactions.get(record.id)!!.amount)
        assertTrue(isReconciled(bank))
    }

    @Test
    fun aFailedWriteOfTheStatusRollsBackAPayment() {
        val card = world.card(bank, "卡A", closingDay = null)
        reconciledOctober(bank)
        world.entryRepo.failOnSave = true

        assertFailsWith<IllegalStateException> { world.pay(card, 500, day(2026, 10, 10), bank) }

        world.entryRepo.failOnSave = false
        assertEquals(emptyList(), world.paymentRepo.getAll())
        assertTrue(isReconciled(bank))
    }

    // ---- 週期紀錄規則產生的紀錄 ----

    private fun monthlyExpense(start: CalendarDate, accountId: String) = RecurringRuleDraft(
        TransactionType.EXPENSE, 200, accountId, null, world.food.id, RecurringPeriod.MONTHLY, start, "月費",
    )

    @Test
    fun aRecordThatARecurringRuleGeneratesInAReconciledMonthReturnsThatAccountAndMonthToNotReconciled() {
        world.recurring.create(monthlyExpense(day(2026, 10, 10), bank.id), day(2026, 9, 30))
        reconciledOctober(bank, cash)

        val result = world.recurring.catchUp(day(2026, 10, 20))

        assertEquals(CatchUpResult.Done(1), result)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, october))
        assertTrue(isReconciled(cash))
    }

    @Test
    fun aCatchUpThatGeneratesRecordsInTwoMonthsReturnsBothMonthsToNotReconciled() {
        world.recurring.create(monthlyExpense(day(2026, 10, 10), bank.id), day(2026, 9, 30))
        reconciledOctober(bank)
        world.reconcile(bank, november)

        val result = world.recurring.catchUp(day(2026, 11, 20))

        assertEquals(CatchUpResult.Done(2), result)
        assertEquals(listOf(false, false), listOf(isReconciled(bank), isReconciled(bank, november)))
    }

    @Test
    fun aRecordThatARecurringRuleOfACardGeneratesReturnsTheCardOfTheMonthToNotReconciled() {
        val card = world.card(bank, "卡A", closingDay = null)
        world.recurring.create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 300, bank.id, null, world.food.id, RecurringPeriod.MONTHLY, day(2026, 10, 10), "卡費", cardId = card.id,
            ),
            day(2026, 9, 30),
        )
        world.reconcile(card, october)
        reconciledOctober(bank)

        world.recurring.catchUp(day(2026, 10, 20))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(card, october))
        assertTrue(isReconciled(bank))
    }

    @Test
    fun aRecordThatARuleOfACardWithACashRewardGeneratesAlsoReturnsTheRewardAccountToNotReconciled() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        world.recurring.create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_000, bank.id, null, world.food.id, RecurringPeriod.MONTHLY, day(2026, 10, 10), "卡費", cardId = card.id,
            ),
            day(2026, 9, 30),
        )
        reconciledOctober(rewardAccount, bank)

        world.recurring.catchUp(day(2026, 10, 20))

        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(rewardAccount, october))
        assertEquals(20L, world.balances.balanceOf(rewardAccount.id))
        assertTrue(isReconciled(bank))
    }

    @Test
    fun aTransferThatARecurringRuleGeneratesReturnsBothAccountsToNotReconciled() {
        world.recurring.create(
            RecurringRuleDraft(TransactionType.TRANSFER, 100, bank.id, cash.id, null, RecurringPeriod.MONTHLY, day(2026, 10, 10), "轉"),
            day(2026, 9, 30),
        )
        reconciledOctober(bank, cash, third)

        world.recurring.catchUp(day(2026, 10, 20))

        assertEquals(listOf(false, false, true), listOf(isReconciled(bank), isReconciled(cash), isReconciled(third)))
    }

    @Test
    fun theRecordThatARuleGeneratesOnTheDayOfTheSaveAlsoReturnsTheMonthToNotReconciled() {
        world.today = day(2026, 11, 5)
        world.reconcile(bank, november)

        val saved = world.recurring.create(monthlyExpense(day(2026, 11, 5), bank.id), day(2026, 11, 5))

        assertEquals(1, saved.generated)
        assertEquals(ReconciliationStatus.UNRECONCILED, world.status(bank, november))
    }

    @Test
    fun aRuleThatGeneratesNothingInAReconciledMonthChangesNoStatus() {
        world.recurring.create(monthlyExpense(day(2026, 12, 10), bank.id), day(2026, 9, 30))
        reconciledOctober(bank)

        assertEquals(CatchUpResult.Done(0), world.recurring.catchUp(day(2026, 10, 20)))

        assertTrue(isReconciled(bank))
    }

    // ---- the keys of a record, for the reminder of the forms ----

    @Test
    fun theKeysOfAnIncomeAreTheAccountAndTheMonthOfItsDate() {
        val record = world.income(bank, 100, day(2026, 10, 10))

        assertEquals(setOf(ReconciliationKey(world.target(bank), october)), world.tracker.keysOf(record))
    }

    @Test
    fun theKeysOfATransferAreItsTwoAccounts() {
        val record = world.transfer(bank, cash, 100, day(2026, 10, 10))

        assertEquals(
            setOf(ReconciliationKey(world.target(bank), october), ReconciliationKey(world.target(cash), october)),
            world.tracker.keysOf(record),
        )
    }

    @Test
    fun theKeysOfACardRecordAreTheCardAndTheMonthAndNotTheAccountOfTheRecord() {
        val card = world.card(bank, "卡A", closingDay = 15)
        val record = world.cardExpense(card, 100, day(2026, 10, 20))

        assertEquals(setOf(ReconciliationKey(world.target(card), october)), world.tracker.keysOf(record))
    }

    @Test
    fun theKeysOfAPaymentAreTheCardAndTheDeductAccount() {
        val card = world.card(bank, "卡A", closingDay = null)
        val payment = world.pay(card, 100, day(2026, 10, 20), cash)

        assertEquals(
            setOf(ReconciliationKey(world.target(card), october), ReconciliationKey(world.target(cash), october)),
            world.tracker.keysOf(payment),
        )
    }

    @Test
    fun aRecordOfAPointsAccountHasNoKeysBecauseAPointsAccountIsNoObject() {
        val pointsAccount = world.points("點數")
        val record = Transaction(
            id = "transaction-9", type = TransactionType.EXPENSE, date = day(2026, 10, 10), amount = 1, accountId = pointsAccount.id,
            categoryId = world.food.id, createdOrder = 9,
        )

        assertEquals(emptySet(), world.tracker.keysOf(record))
    }

    @Test
    fun aTransferFromOrToAPointsAccountKeepsOnlyTheOtherAccount() {
        val pointsAccount = world.points("點數")
        val record = Transaction(
            id = "transaction-9", type = TransactionType.TRANSFER, date = day(2026, 10, 10), amount = 1, accountId = pointsAccount.id,
            toAccountId = bank.id, createdOrder = 9,
        )

        assertEquals(setOf(ReconciliationKey(world.target(bank), october)), world.tracker.keysOf(record))
    }
}
