package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.DomainException
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardDraft
import com.accountingapp.domain.card.CardPayment
import com.accountingapp.domain.card.RewardRate
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.reconciliation.ReconciliationEntry
import com.accountingapp.domain.reconciliation.ReconciliationKey
import com.accountingapp.domain.reconciliation.ReconciliationStatus
import com.accountingapp.domain.reconciliation.ReconciliationWorld
import com.accountingapp.domain.reconciliation.day
import com.accountingapp.domain.reconciliation.month
import com.accountingapp.domain.store.StoreDraft
import com.accountingapp.domain.store.StoreService
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import com.accountingapp.domain.transaction.toTransaction
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The reminder for a reconciled month in the record form and in the payment form, for a save and for a delete
 * (收支紀錄.md 使用流程 step 14 and 已對帳月份的提醒; 收支紀錄-新增編輯.md 新增、編輯 情境 點擊儲存, 已對帳月份提醒 Dialog, 刪除 Dialog 情境;
 * 信用卡-繳款.md 繳款 情境 and 刪除 Dialog 情境; 每月對帳.md 紀錄變更與對帳狀態; decision D-109).
 *
 * Today is 2026/11/05. 活存 holds the records and is reconciled for 2026/10 where a test says so.
 */
class ReconciledReminderTest {
    private val world = ReconciliationWorld()
    private val october = month(2026, 10)
    private val november = month(2026, 11)
    private val bank = world.current("活存", 10_000)
    private val cash = world.cash("現金", 2_000)

    private fun recordModel(editId: String? = null, withService: Boolean = true) = RecordFormModel(
        world.transactions, world.accounts, world.categories, world.balances, { world.today }, editId,
        cards = world.cards, reconciliation = if (withService) world.reconciliation else null,
    )

    private fun opened(editId: String? = null, withService: Boolean = true): RecordFormModel {
        val m = recordModel(editId, withService)
        m.open()
        if (editId != null) assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())
        return m
    }

    private fun payModel(entry: PaymentFormEntry, withService: Boolean = true) = PaymentFormModel(
        world.payments, world.cards, world.accounts, world.unpaid, world.balances, { world.today }, entry,
        reconciliation = if (withService) world.reconciliation else null,
    )

    private fun openedPay(entry: PaymentFormEntry, withService: Boolean = true): PaymentFormModel {
        val m = payModel(entry, withService)
        m.open()
        assertNull(m.finishEntryRead(m.readEntry()))
        m.finishOptionsRead(m.readOptions())
        return m
    }

    private fun save(m: RecordFormModel): SaveOutcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

    private fun saveAnywayMinimum(m: RecordFormModel): SaveOutcome = m.finishSave(m.performSave(assertNotNull(m.tapSaveAnyway())))

    private fun saveAnywayReconciled(m: RecordFormModel): SaveOutcome =
        m.finishSave(m.performSave(assertNotNull(m.tapReconciledSaveAnyway())))

    private fun deleteOf(m: RecordFormModel): DeleteOutcome {
        assertTrue(m.tapDelete())
        return m.finishDelete(m.performDelete(assertNotNull(m.beginDelete())))
    }

    private fun deleteAnyway(m: RecordFormModel): DeleteOutcome {
        val id = assertNotNull(m.tapReconciledDeleteAnyway())
        return m.finishDelete(m.performDelete(id, reconciledConfirmed = true))
    }

    private fun paySave(m: PaymentFormModel): PaymentSaveOutcome = m.finishSave(m.performSave(assertNotNull(m.beginSave())))

    private fun paySaveAnywayMinimum(m: PaymentFormModel): PaymentSaveOutcome =
        m.finishSave(m.performSave(assertNotNull(m.tapMinimumConfirm())))

    private fun paySaveAnywayReconciled(m: PaymentFormModel): PaymentSaveOutcome =
        m.finishSave(m.performSave(assertNotNull(m.tapReconciledSaveAnyway())))

    private fun payDelete(m: PaymentFormModel): PaymentDeleteOutcome {
        assertTrue(m.tapDelete())
        return m.finishDelete(m.performDelete(assertNotNull(m.beginDelete())))
    }

    private fun payDeleteAnyway(m: PaymentFormModel): PaymentDeleteOutcome {
        val id = assertNotNull(m.tapReconciledDeleteAnyway())
        return m.finishDelete(m.performDelete(id, reconciledConfirmed = true))
    }

    private fun lines(outcome: SaveOutcome) = assertIs<SaveOutcome.ConfirmReconciled>(outcome).lines.map { it.text }

    private fun deleteLines(outcome: DeleteOutcome) = assertIs<DeleteOutcome.ConfirmReconciled>(outcome).lines.map { it.text }

    private fun payLines(outcome: PaymentSaveOutcome) = assertIs<PaymentSaveOutcome.ConfirmReconciled>(outcome).lines.map { it.text }

    private fun payDeleteLines(outcome: PaymentDeleteOutcome) = assertIs<PaymentDeleteOutcome.ConfirmReconciled>(outcome).lines.map { it.text }

    private fun statusOf(account: Account, month: YearMonth = october) = world.status(account, month)

    private fun statusOf(card: Card, month: YearMonth = october) = world.status(card, month)

    private fun stored(record: Transaction): Transaction? = world.transactionRepo.get(record.id)

    private fun storedPayment(payment: CardPayment): CardPayment? = world.paymentRepo.get(payment.id)

    // ---- the texts of the dialog (已對帳月份提醒 Dialog 欄位說明) ----

    @Test
    fun theDialogHasTheTitleBodiesAndButtonsOfTheSpecification() {
        assertEquals("紀錄所在月份已對帳", ReconciledReminderTexts.TITLE)
        assertEquals("儲存後，下列帳戶或信用卡在該月份將改為未對帳，是否仍要儲存？", ReconciledReminderTexts.SAVE_BODY)
        assertEquals("刪除後，下列帳戶或信用卡在該月份將改為未對帳，是否仍要刪除？", ReconciledReminderTexts.DELETE_BODY)
        assertEquals("返回", ReconciledReminderTexts.BACK_LABEL)
        assertEquals("仍要儲存", ReconciledReminderTexts.SAVE_CONFIRM_LABEL)
        assertEquals("仍要刪除", ReconciledReminderTexts.DELETE_CONFIRM_LABEL)
    }

    @Test
    fun aLineIsTheNameAColonAndTheMonthAsYearSlashMonth() {
        val line = ReconciledLine("活存", "2026/10")

        assertEquals("活存：2026/10", line.text)
        assertEquals("活存", line.objectName)
        assertEquals("2026/10", line.monthText)
    }

    @Test
    fun aMonthBelowTenIsWrittenWithTwoDigits() {
        val record = world.expense(bank, 100, day(2026, 3, 10))
        world.reconcile(bank, month(2026, 3))
        val m = opened(record.id)
        m.setDate(day(2026, 11, 2))

        assertEquals(listOf("活存：2026/03"), lines(save(m)))
    }

    @Test
    fun theDialogOfASaveShowsTheSaveBodyWithOneLinePerObjectAndTheButtonsBackAndSaveAnyway() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 10))

        save(m)

        val dialog = assertNotNull(m.view().reconciledDialog)
        assertEquals("紀錄所在月份已對帳", dialog.title)
        assertEquals("儲存後，下列帳戶或信用卡在該月份將改為未對帳，是否仍要儲存？", dialog.body)
        assertEquals(listOf("活存：2026/10"), dialog.lines.map { it.text })
        assertEquals("返回", dialog.backLabel)
        assertEquals("仍要儲存", dialog.confirmLabel)
    }

    @Test
    fun theDialogOfADeleteShowsTheDeleteBodyAndTheButtonsBackAndDeleteAnyway() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)

        deleteOf(m)

        val dialog = assertNotNull(m.view().reconciledDialog)
        assertEquals("紀錄所在月份已對帳", dialog.title)
        assertEquals("刪除後，下列帳戶或信用卡在該月份將改為未對帳，是否仍要刪除？", dialog.body)
        assertEquals(listOf("活存：2026/10"), dialog.lines.map { it.text })
        assertEquals("返回", dialog.backLabel)
        assertEquals("仍要刪除", dialog.confirmLabel)
    }

    @Test
    fun theDialogIsClosedBeforeAnySaveOrDelete() {
        assertNull(opened().view().reconciledDialog)
        assertNull(openedPay(PaymentFormEntry.Add(payCard.id)).view().reconciledDialog)
    }

    // ---- 點擊儲存 of the record form: the row of the reconciled month ----

    @Test
    fun anEditOfARecordOfTheAccountInReconciledOctoberToNovemberShowsTheReminderWithTheLineOfOctober() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 10))

        val outcome = save(m)

        assertEquals(listOf("活存：2026/10"), lines(outcome))
    }

    @Test
    fun theReminderSavesNothingAndKeepsTheStatusAndTheForm() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 10))
        val formBefore = m.state.form

        save(m)

        assertEquals(day(2026, 10, 10), stored(record)?.date)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
        assertEquals(formBefore, m.state.form)
        assertFalse(m.state.saving)
        assertNull(m.state.saveError)
    }

    @Test
    fun anAddInAReconciledMonthShowsTheReminderAndSavesNothing() {
        world.expense(bank, 100, day(2026, 10, 2))
        world.reconcile(bank, october)
        val m = opened()
        m.setDate(day(2026, 10, 20))
        m.setAmount("300")
        m.selectAccount(bank.id)
        m.selectCategory(world.food.id)

        val outcome = save(m)

        assertEquals(listOf("活存：2026/10"), lines(outcome))
        assertEquals(1, world.transactionRepo.getAll().size)
    }

    @Test
    fun anAddInAMonthThatIsNotReconciledSavesAtOnce() {
        world.reconcile(bank, october)
        val m = opened()
        m.setDate(day(2026, 11, 3))
        m.setAmount("300")
        m.selectAccount(bank.id)
        m.selectCategory(world.food.id)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), save(m))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aSaveOfAnAccountThatIsNotReconciledInThatMonthSavesAtOnceEvenWhenAnotherAccountIs() {
        val record = world.expense(cash, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), save(m))
    }

    @Test
    fun aMonthWithNoStatusAtAllShowsNoReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        val m = opened(record.id)
        m.setAmount("600")

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), save(m))
    }

    @Test
    fun anEditThatStaysInTheReconciledMonthShowsTheReminderOfThatMonth() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("700")

        assertEquals(listOf("活存：2026/10"), lines(save(m)))
    }

    @Test
    fun anEditThatMovesARecordFromAnUnreconciledMonthIntoAReconciledMonthShowsTheMonthAfter() {
        val record = world.expense(bank, 500, day(2026, 11, 3))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setDate(day(2026, 10, 20))

        assertEquals(listOf("活存：2026/10"), lines(save(m)))
    }

    @Test
    fun anEditBetweenTwoReconciledMonthsListsBothMonthsOfTheObjectInOrder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        world.reconcile(bank, november)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 3))

        assertEquals(listOf("活存：2026/10", "活存：2026/11"), lines(save(m)))
    }

    @Test
    fun theMonthsOfOneObjectAreSortedAscendingWhateverTheOrderOfTheRecordBeforeAndAfter() {
        val record = world.expense(bank, 500, day(2026, 11, 3))
        world.reconcile(bank, october)
        world.reconcile(bank, november)
        val m = opened(record.id)
        m.setDate(day(2026, 10, 10))

        assertEquals(listOf("活存：2026/10", "活存：2026/11"), lines(save(m)))
    }

    @Test
    fun aMonthWithASavedActualAmountThatIsNotReconciledShowsNoReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.saveActual(bank, october, 12_345)
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(bank))
        assertNotNull(world.entryStore.getAll().singleOrNull())
        val m = opened(record.id)
        m.setAmount("600")

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), save(m))
    }

    @Test
    fun aMonthThatTheCancelOfTheReconciliationReturnedToNotReconciledShowsNoReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        world.cancel(world.target(bank), october)
        val m = opened(record.id)
        m.setAmount("600")

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), save(m))
    }

    @Test
    fun aPostedCashRewardIsNotSavedAndShowsNoReminder() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        val purchase = world.cardExpense(card, 1_000, day(2026, 10, 10))
        world.reconcile(rewardAccount, october)
        val reward = world.transactionRepo.getAll().single { it.rewardForId == purchase.id }
        val m = opened(reward.id)
        m.setAmount("30")

        assertEquals(SaveOutcome.Stay("儲存失敗，請重新操作。"), save(m))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(rewardAccount))
    }

    @Test
    fun theFirstDayAndTheLastDayBelongToTheirMonth() {
        val record = world.expense(bank, 500, day(2026, 10, 31))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 1))

        assertEquals(listOf("活存：2026/10"), lines(save(m)))
    }

    @Test
    fun anEditThatMovesTheRecordToAnotherAccountListsTheReconciledOneOfBeforeAndAfterByName() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        world.reconcile(cash, october)
        val m = opened(record.id)
        m.selectAccount(cash.id)

        assertEquals(listOf("活存：2026/10", "現金：2026/10"), lines(save(m)))
    }

    @Test
    fun anEditToAnAccountThatIsNotReconciledListsOnlyTheAccountBefore() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.selectAccount(cash.id)

        assertEquals(listOf("活存：2026/10"), lines(save(m)))
    }

    @Test
    fun aTransferListsOnlyTheAccountsOfItThatAreReconciled() {
        val third = world.cash("第三帳戶", 0)
        val record = world.transfer(bank, cash, 300, day(2026, 10, 10))
        world.reconcile(cash, october)
        world.reconcile(third, october)
        val m = opened(record.id)
        m.setAmount("400")

        assertEquals(listOf("現金：2026/10"), lines(save(m)))
    }

    @Test
    fun aTransferListsBothAccountsInOrderOfName() {
        val record = world.transfer(bank, cash, 300, day(2026, 10, 10))
        world.reconcile(bank, october)
        world.reconcile(cash, october)
        val m = opened(record.id)
        m.setAmount("400")

        assertEquals(listOf("活存：2026/10", "現金：2026/10"), lines(save(m)))
    }

    @Test
    fun theNamesAreSortedWithoutRegardToLetterCaseAndNotByTheCodeOfTheLetter() {
        val upper = world.cash("B帳戶", 0)
        val lower = world.cash("a帳戶", 0)
        val record = world.transfer(upper, lower, 100, day(2026, 10, 10))
        world.reconcile(upper, october)
        world.reconcile(lower, october)
        val m = opened(record.id)
        m.setAmount("200")

        assertEquals(listOf("a帳戶：2026/10", "B帳戶：2026/10"), lines(save(m)))
    }

    @Test
    fun anAccountOfAnotherMonthThanTheRecordDateIsNotListed() {
        val record = world.expense(bank, 500, day(2026, 11, 3))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), save(m))
    }

    @Test
    fun anArchivedAccountThatTheRecordKeepsIsListedByItsName() {
        val old = world.cash("舊帳戶", 0)
        val record = world.expense(old, 500, day(2026, 10, 10))
        world.reconcile(old, october)
        world.archive(old)
        val m = opened(record.id)
        m.setAmount("600")

        assertEquals(listOf("舊帳戶：2026/10"), lines(save(m)))
    }

    // ---- the order of the checks of 點擊儲存 ----

    @Test
    fun aSaveThatAlsoBreaksAMinimumBalanceShowsTheMinimumBalanceDialogFirst() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = opened(record.id)
        m.setAmount("2600")

        val first = save(m)

        assertEquals(listOf("低餘額：儲存後餘額 NT$ 400，存款下限 NT$ 1,000"), assertIs<SaveOutcome.ConfirmMinimum>(first).lines.map { it.text })
        assertNotNull(m.view().minimumDialog)
        assertNull(m.view().reconciledDialog)
        assertEquals(500, stored(record)?.amount)
    }

    @Test
    fun theReminderShowsAfterTheMinimumBalanceDialogIsConfirmed() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = opened(record.id)
        m.setAmount("2600")
        save(m)

        val second = saveAnywayMinimum(m)

        assertEquals(listOf("低餘額：2026/10"), lines(second))
        assertNull(m.view().minimumDialog)
        assertNotNull(m.view().reconciledDialog)
        assertEquals(500, stored(record)?.amount)
    }

    @Test
    fun backOnTheMinimumBalanceDialogOfASaveInAReconciledMonthShowsNoReminderAndKeepsTheInput() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = opened(record.id)
        m.setAmount("2600")
        assertIs<SaveOutcome.ConfirmMinimum>(save(m))
        val formBefore = m.state.form

        m.tapKeepEditing()

        assertNull(m.view().minimumDialog)
        assertNull(m.view().reconciledDialog)
        assertEquals("2600", m.view().form.amountText)
        assertEquals(formBefore, m.state.form)
        assertFalse(m.state.saving)
        assertTrue(m.view().canSave)
        assertEquals(500, stored(record)?.amount)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(low))
    }

    @Test
    fun theSaveAfterTheReminderThatFollowedTheMinimumBalanceDialogSavesTheRecord() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = opened(record.id)
        m.setAmount("2600")
        save(m)
        saveAnywayMinimum(m)

        val third = saveAnywayReconciled(m)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), third)
        assertEquals(2_600, stored(record)?.amount)
    }

    @Test
    fun theReminderAfterTheMinimumBalanceDialogKeepsTheConfirmationOfThatDialog() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = opened(record.id)
        m.setAmount("2600")
        save(m)
        saveAnywayMinimum(m)

        val request = assertNotNull(m.tapReconciledSaveAnyway())

        assertTrue(request.minimumConfirmed)
        assertTrue(request.reconciledConfirmed)
    }

    @Test
    fun theMinimumBalanceDialogCanShowAfterTheReminderWasConfirmed() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        // Another write on the same device lowers the balance before the tap: the save of 600 now goes below the minimum.
        world.expense(low, 1_500, day(2026, 11, 3))

        val second = saveAnywayReconciled(m)

        assertEquals(listOf("低餘額：儲存後餘額 NT$ 900，存款下限 NT$ 1,000"), assertIs<SaveOutcome.ConfirmMinimum>(second).lines.map { it.text })
    }

    @Test
    fun theMinimumBalanceDialogThatShowsAfterTheReminderWasConfirmedKeepsTheConfirmationOfTheReminder() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        world.expense(low, 1_500, day(2026, 11, 3))
        saveAnywayReconciled(m)

        val third = saveAnywayMinimum(m)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), third)
        assertNull(m.view().reconciledDialog)
        assertEquals(600, stored(record)?.amount)
    }

    @Test
    fun aNewSaveDoesNotKeepTheConfirmationOfTheReminderOfTheEarlierSave() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        world.expense(low, 1_500, day(2026, 11, 3))
        saveAnywayReconciled(m)
        // The user goes back to the form and starts a new save: the reminder asks again after the minimum balance dialog.
        m.tapKeepEditing()
        save(m)

        assertEquals(listOf("低餘額：2026/10"), lines(saveAnywayMinimum(m)))
    }

    @Test
    fun aNewSaveAfterBackDoesNotKeepTheMinimumConfirmationOfTheEarlierSave() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = opened(record.id)
        m.setAmount("2600")
        save(m)
        saveAnywayMinimum(m)
        m.tapReconciledBack()
        m.setAmount("600")
        save(m)

        val request = assertNotNull(m.tapReconciledSaveAnyway())

        assertFalse(request.minimumConfirmed)
    }

    @Test
    fun aSaveWithNoMinimumBalanceDialogAsksForTheReminderWithTheMinimumNotConfirmed() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)

        val request = assertNotNull(m.tapReconciledSaveAnyway())

        assertFalse(request.minimumConfirmed)
        assertTrue(request.reconciledConfirmed)
    }

    @Test
    fun aSaveThatOnlyBreaksAMinimumBalanceShowsOnlyTheMinimumBalanceDialog() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val m = opened()
        m.setAmount("2500")
        m.selectAccount(low.id)
        m.selectCategory(world.food.id)
        m.setDate(day(2026, 11, 3))

        assertIs<SaveOutcome.ConfirmMinimum>(save(m))
        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), saveAnywayMinimum(m))
    }

    @Test
    fun aRecordThatIsGoneIsReportedBeforeTheReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        world.transactionRepo.delete(record.id)

        assertEquals(SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。"), save(m))
        assertNull(m.view().reconciledDialog)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun anAccountArchivedSinceTheChoiceIsReportedBeforeTheReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        world.reconcile(cash, october)
        val m = opened(record.id)
        m.selectAccount(cash.id)
        world.archive(cash)

        val outcome = save(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(現金)已封存，請重新選擇。", setOf(FormField.Account)), outcome)
        assertNull(m.view().reconciledDialog)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(cash))
    }

    @Test
    fun aCategoryDisabledSinceTheChoiceIsReportedBeforeTheReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val transport = world.categories.add(CategoryType.EXPENSE, "交通")
        val m = opened(record.id)
        m.selectCategory(transport.id)
        world.categories.disable(transport.id)

        val outcome = save(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，分類(交通)已停用，請重新選擇。", setOf(FormField.Category)), outcome)
        assertNull(m.view().reconciledDialog)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aCardArchivedSinceTheChoiceIsReportedBeforeTheReminder() {
        val card = world.card(bank, "卡A")
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        world.reconcile(card, october)
        val m = opened(record.id)
        m.selectPaymentMethod(card.id)
        world.archive(card)

        val outcome = save(m)

        assertEquals(SaveOutcome.Stay(RecordPaymentTexts.cardArchivedMessage("卡A"), setOf(FormField.Card)), outcome)
        assertNull(m.view().reconciledDialog)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(card))
    }

    @Test
    fun aStoreDisabledSinceTheChoiceIsReportedBeforeTheReminder() {
        val stores = StoreService(world.storeRepo, world.transactionRepo)
        val shop = stores.add(StoreDraft("全聯"))
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = RecordFormModel(
            world.transactions, world.accounts, world.categories, world.balances, { world.today }, record.id,
            stores = stores, cards = world.cards, reconciliation = world.reconciliation,
        )
        m.open()
        assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        assertNotNull(m.openStorePicker()).tapStore(shop.id)
        stores.disable(shop.id)

        val outcome = save(m)

        assertEquals(SaveOutcome.Stay(RecordStoreTexts.storeDisabledMessage("全聯"), setOf(FormField.Store)), outcome)
        assertNull(m.view().reconciledDialog)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aSaveThatDoesNotStartForAnEmptyAmountShowsNoReminderAndKeepsTheStatus() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("")

        val started = m.beginSave()

        assertFalse(m.view().canSave)
        assertNull(started)
        assertNull(m.view().reconciledDialog)
        assertNull(m.view().minimumDialog)
        assertEquals(500, stored(record)?.amount)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun anAccountArchivedAfterTheReminderOfASaveIsReportedByTheSaveRowsWhenTheUserConfirms() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.selectAccount(cash.id)
        assertEquals(listOf("活存：2026/10"), lines(save(m)))
        world.archive(cash)

        val outcome = saveAnywayReconciled(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，帳戶(現金)已封存，請重新選擇。", setOf(FormField.Account)), outcome)
        assertEquals(bank.id, stored(record)?.accountId)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aRecordThatIsGoneAfterTheReminderOfASaveIsReportedByTheSaveRowsWhenTheUserConfirms() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        assertEquals(listOf("活存：2026/10"), lines(save(m)))
        world.transactionRepo.delete(record.id)

        assertEquals(SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。"), saveAnywayReconciled(m))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aRecordThatIsGoneAfterTheReminderOfADeleteIsReportedByTheDeleteRowsWhenTheUserConfirms() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        assertEquals(listOf("活存：2026/10"), deleteLines(deleteOf(m)))
        world.transactionRepo.delete(record.id)

        assertEquals(DeleteOutcome.GoBack("刪除失敗，此紀錄已不存在。"), deleteAnyway(m))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    private fun openedWithStores(stores: StoreService, editId: String): RecordFormModel {
        val m = RecordFormModel(
            world.transactions, world.accounts, world.categories, world.balances, { world.today }, editId,
            stores = stores, cards = world.cards, reconciliation = world.reconciliation,
        )
        m.open()
        assertNull(m.finishRecordRead(m.readRecord()))
        m.finishOptionsRead(m.readOptions())
        m.finishStoreOptionsRead(m.readStoreOptions())
        return m
    }

    @Test
    fun aCategoryDisabledSinceTheChoiceIsReportedBeforeTheMinimumBalanceDialog() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val transport = world.categories.add(CategoryType.EXPENSE, "交通")
        val m = opened(record.id)
        m.selectCategory(transport.id)
        m.setAmount("2600")
        world.categories.disable(transport.id)

        val outcome = save(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，分類(交通)已停用，請重新選擇。", setOf(FormField.Category)), outcome)
        assertEquals(500, stored(record)?.amount)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(low))
    }

    @Test
    fun aStoreDisabledSinceTheChoiceIsReportedBeforeTheMinimumBalanceDialog() {
        val stores = StoreService(world.storeRepo, world.transactionRepo)
        val shop = stores.add(StoreDraft("全聯"))
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = openedWithStores(stores, record.id)
        assertNotNull(m.openStorePicker()).tapStore(shop.id)
        m.setAmount("2600")
        stores.disable(shop.id)

        val outcome = save(m)

        assertEquals(SaveOutcome.Stay(RecordStoreTexts.storeDisabledMessage("全聯"), setOf(FormField.Store)), outcome)
        assertEquals(500, stored(record)?.amount)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(low))
    }

    @Test
    fun aRecordWithADisabledOwnCategoryThatIsGoneAfterTheReminderIsReportedAsGoneWhenTheUserConfirms() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        world.categories.disable(world.food.id)
        m.setAmount("600")
        assertEquals(listOf("活存：2026/10"), lines(save(m)))
        world.transactionRepo.delete(record.id)

        assertEquals(SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。"), saveAnywayReconciled(m))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aCategoryDisabledAfterTheReminderOfASaveIsReportedByTheSaveRowsWhenTheUserConfirms() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val transport = world.categories.add(CategoryType.EXPENSE, "交通")
        val m = opened(record.id)
        m.selectCategory(transport.id)
        assertEquals(listOf("活存：2026/10"), lines(save(m)))
        world.categories.disable(transport.id)

        val outcome = saveAnywayReconciled(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，分類(交通)已停用，請重新選擇。", setOf(FormField.Category)), outcome)
        assertEquals(world.food.id, stored(record)?.categoryId)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aCardArchivedAfterTheReminderOfASaveIsReportedByTheSaveRowsWhenTheUserConfirms() {
        val card = world.card(bank, "卡A")
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        world.reconcile(card, october)
        val m = opened(record.id)
        m.selectPaymentMethod(card.id)
        assertTrue(lines(save(m)).contains("活存：2026/10"))
        world.archive(card)

        val outcome = saveAnywayReconciled(m)

        assertEquals(SaveOutcome.Stay(RecordPaymentTexts.cardArchivedMessage("卡A"), setOf(FormField.Card)), outcome)
        assertNull(stored(record)?.cardId)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(card))
    }

    @Test
    fun aStoreDisabledAfterTheReminderOfASaveIsReportedByTheSaveRowsWhenTheUserConfirms() {
        val stores = StoreService(world.storeRepo, world.transactionRepo)
        val shop = stores.add(StoreDraft("全聯"))
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = openedWithStores(stores, record.id)
        assertNotNull(m.openStorePicker()).tapStore(shop.id)
        assertEquals(listOf("活存：2026/10"), lines(save(m)))
        stores.disable(shop.id)

        val outcome = saveAnywayReconciled(m)

        assertEquals(SaveOutcome.Stay(RecordStoreTexts.storeDisabledMessage("全聯"), setOf(FormField.Store)), outcome)
        assertNull(stored(record)?.storeId)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    // ---- the order of the checks as one set ----
    // 收支紀錄-新增編輯.md 點擊儲存 (record form, 由上而下判斷，符合即停止):
    //   validation, record gone, account archived, category disabled, card archived, store disabled, minimum balance, reminder, write.
    // 收支紀錄-新增編輯.md 刪除 Dialog 情境: record gone, reminder, write.
    // 信用卡-繳款.md 點擊儲存: payment gone, card archived (add), deduct account archived, minimum balance, reminder, write.
    // 信用卡-繳款.md 刪除 Dialog 情境: payment gone, reminder, write.
    // Each case makes two checks hold in one save or delete (each adjacent pair, each check against the minimum balance block, each check
    // against the reminder block where the pair can be seen, and each check again after 仍要儲存 or 仍要刪除) and expects the outcome of the
    // earlier check. Before it saves or deletes, each case proves its conditions with `must`: the dialog would show for this input, and the
    // earlier row would refuse this input. In a case "after the reminder" the reminder shows for the input first, and the object turns
    // invalid or gone after that. Each case has a world of its own.
    // A check of the record save (validation, record gone, archived account or card, disabled category or store) and the reminder never hold
    // together: with the record gone, or with a draft that the save refuses, the reminder has no line (TransactionService.kt
    // recordsAffectedBySave, recordsAffectedByDelete), so the order of those pairs cannot be seen and has no case. The same is true for the
    // record delete (record gone) and the payment delete (payment gone: no stored payment, no line for the reminder). For the payment save
    // the gone row and the reminder hold together only when the status is set after the payment that the case adds (an add resets it).

    private class OrderCase<T>(val name: String, val expected: T, val run: () -> T)

    private fun <T> assertOrder(cases: List<OrderCase<T>>) {
        val failures = cases.mapNotNull { case ->
            val actual = try {
                case.run()
            } catch (e: AssertionError) {
                return@mapNotNull "${case.name}: ${e.message}"
            }
            if (actual == case.expected) null else "${case.name}: expected ${case.expected}, got $actual"
        }
        assertTrue(failures.isEmpty(), failures.joinToString("\n"))
    }

    /** A world for one case of the record form: 低餘額 (TWD, initial 3,000, minimum balance 1,000) holds the record. */
    private class RecordOrderWorld(private val refusal: Boolean = false) {
        val w = ReconciliationWorld()
        val stores = StoreService(w.storeRepo, w.transactionRepo)
        val low = w.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        private val base = TransactionFormModel(w.transactions, w.accounts, w.categories, w.balances, stores, w.cards, w.reconciliation)
        private val model = RecordFormModel(
            w.transactions, w.accounts, w.categories, w.balances, { w.today }, null, stores = stores, cards = w.cards, reconciliation = w.reconciliation,
        )
        private val currencyOf: (String?) -> Currency? = { id -> id?.let(w.accounts::get)?.currency }

        /** Expense 500 on 低餘額 on 2026/10/10: the balance is 2,500, and an amount of 2,600 takes it to 400, below the minimum. */
        fun expense(): Transaction = w.expense(low, 500, day(2026, 10, 10))

        fun form(record: Transaction): TransactionForm = assertNotNull(base.load(record.id))

        /** Saves the form. A case that expects a refusal first has 低餘額 reconciled (see [reconcileWhenARefusalIsExpectedThen]). */
        fun save(form: TransactionForm, editId: String?, minimumConfirmed: Boolean = false, reconciledConfirmed: Boolean = false): SaveOutcome =
            reconcileWhenARefusalIsExpectedThen { model.performSave(RecordSaveRequest(form, editId, minimumConfirmed, reconciledConfirmed)) }

        /** Deletes the record. A case that expects a refusal first has 低餘額 reconciled (see [reconcileWhenARefusalIsExpectedThen]). */
        fun delete(id: String, reconciledConfirmed: Boolean = false): DeleteOutcome =
            reconcileWhenARefusalIsExpectedThen { model.performDelete(id, reconciledConfirmed) }

        /**
         * A case that expects a refusal has 低餘額 reconciled for 2026/10 when it saves or deletes, so that the reminder would show if the
         * refusal did not come first. Any other case runs [run] as it is.
         */
        private fun <T> reconcileWhenARefusalIsExpectedThen(run: () -> T): T {
            if (refusal && w.status(low, month(2026, 10)) != ReconciliationStatus.RECONCILED) reconcileLow()
            return run()
        }

        /** The assertion step of a case that expects a refusal: the status of 低餘額 is still 已對帳 after the refusal. */
        fun assertTheStatusIsKeptWhenARefusalIsExpected() {
            if (refusal) assertEquals(ReconciliationStatus.RECONCILED, w.status(low, month(2026, 10)), "the status of 低餘額 after the refusal")
        }

        fun gone(record: Transaction) {
            w.transactionRepo.delete(record.id)
        }

        fun reconcileLow() = w.reconcile(low, month(2026, 10))

        /** 封存戶 (initial 3,000, minimum balance 1,000), still open: an amount of 2,600 on it takes it to 400. */
        fun newAccount(): Account = w.accounts.create("封存戶", AccountType.CURRENT, 3_000, minimumBalance = 1_000)

        fun archivedAccount(): String {
            val account = newAccount()
            w.archive(account)
            return account.id
        }

        fun newCategory(type: CategoryType = CategoryType.EXPENSE): String = w.categories.add(type, "交通").id

        fun disabledCategory(type: CategoryType = CategoryType.EXPENSE): String {
            val id = newCategory(type)
            w.categories.disable(id)
            return id
        }

        /** 卡A, bound to 低餘額, chosen as the payment method of [form]. */
        fun withCard(form: TransactionForm): Pair<TransactionForm, Card> {
            val card = w.card(low, "卡A")
            return RecordFormRules.selectPaymentMethod(form, card.id, currencyOf) to card
        }

        fun withArchivedCard(form: TransactionForm): TransactionForm {
            val (next, card) = withCard(form)
            w.archive(card)
            return next
        }

        fun newStore(): String = stores.add(StoreDraft("全聯")).id

        fun disabledStore(): String {
            val id = newStore()
            stores.disable(id)
            return id
        }

        fun disableOwnCategory() = w.categories.disable(w.food.id)

        fun failNextWrite() {
            w.flakyTransactions.failNextSave = true
        }

        fun failStatusWrite() {
            w.entryRepo.failOnSave = true
        }

        // The conditions of the cases, asked of the data and the services, not of the model that the case tests.
        private fun stored(id: String?): Transaction? = id?.let(w.transactionRepo::get)

        private fun draftOf(form: TransactionForm) = RecordFormRules.draftOf(form, currencyOf)

        fun invalid(form: TransactionForm): Boolean = !RecordFormRules.validate(form, currencyOf).canSave

        fun isGone(id: String): Boolean = stored(id) == null

        /** The account of [form] is archived and is not an account of the stored record. */
        fun accountRefused(form: TransactionForm, id: String): Boolean {
            val own = setOfNotNull(stored(id)?.accountId, stored(id)?.toAccountId)
            return listOf(form.accountId, form.toAccountId).any { account -> account != null && w.accounts.get(account)?.archived == true && account !in own }
        }

        fun categoryRefused(form: TransactionForm, id: String): Boolean =
            form.categoryId?.let(w.categories::get)?.let { !it.enabled && it.id != stored(id)?.categoryId } == true

        fun cardRefused(form: TransactionForm, id: String): Boolean =
            form.cardId?.let(w.cards::get)?.let { it.archived && it.id != stored(id)?.cardId } == true

        fun storeRefused(form: TransactionForm, id: String): Boolean =
            form.storeId?.let(stores::get)?.let { !it.enabled && it.id != stored(id)?.storeId } == true

        /** The minimum balance dialog would show for [form]: the save takes an account below its minimum balance. */
        fun minimumShown(form: TransactionForm, id: String): Boolean {
            val original = stored(id)
            val replacement = draftOf(form).toTransaction(id = id, createdOrder = original?.createdOrder ?: 0)
            return w.balances.minimumBalanceBreaches(original, replacement).isNotEmpty()
        }

        /** The reminder would show for [form]: the save touches an object of a reconciled month. */
        fun reminderShown(form: TransactionForm, id: String): Boolean =
            w.reconciliation.reconciledByRecords(w.transactions.recordsAffectedBySave(id, draftOf(form))).isNotEmpty()

        /** The reminder would show for the delete of the record. */
        fun deleteReminderShown(id: String): Boolean = w.reconciliation.reconciledByRecords(w.transactions.recordsAffectedByDelete(id)).isNotEmpty()

        fun writeWouldFail(): Boolean = w.flakyTransactions.failNextSave

        fun statusWriteWouldFail(): Boolean = w.entryRepo.failOnSave
    }

    private val tooLongNote = "備".repeat(101)
    private val goneMessage = SaveOutcome.GoBack("儲存失敗，此紀錄已不存在。")
    private val invalidMessage = SaveOutcome.Stay("儲存失敗，請重新操作。")
    private val accountMessage = SaveOutcome.Stay("儲存失敗，帳戶(封存戶)已封存，請重新選擇。", setOf(FormField.Account))
    private val categoryMessage = SaveOutcome.Stay("儲存失敗，分類(交通)已停用，請重新選擇。", setOf(FormField.Category))
    private val cardMessage = SaveOutcome.Stay(RecordPaymentTexts.cardArchivedMessage("卡A"), setOf(FormField.Card))
    private val storeMessage = SaveOutcome.Stay(RecordStoreTexts.storeDisabledMessage("全聯"), setOf(FormField.Store))

    private fun recordCase(name: String, expected: SaveOutcome, block: RecordOrderWorld.() -> SaveOutcome) =
        OrderCase(name, expected) {
            val world = RecordOrderWorld(refusal = expected is SaveOutcome.Stay || expected is SaveOutcome.GoBack)
            val outcome = world.block()
            world.assertTheStatusIsKeptWhenARefusalIsExpected()
            outcome
        }

    private fun isMinimum(outcome: SaveOutcome) = outcome is SaveOutcome.ConfirmMinimum

    private fun isReminder(outcome: SaveOutcome) = outcome is SaveOutcome.ConfirmReconciled

    @Test
    fun eachCheckOfTheRecordSaveComesBeforeTheNextCheckAndBeforeBothDialogs() {
        assertOrder(
            listOf(
                // adjacent pairs
                recordCase("validation before record gone", invalidMessage) {
                    val r = expense(); val f = form(r).copy(note = tooLongNote); gone(r)
                    must("the validation refuses the input", invalid(f)); must("the record is gone", isGone(r.id))
                    save(f, r.id)
                },
                recordCase("record gone before account archived", goneMessage) {
                    val r = expense(); val f = form(r).copy(accountId = archivedAccount()); gone(r)
                    must("the record is gone", isGone(r.id)); must("the account row would refuse the input", accountRefused(f, r.id))
                    save(f, r.id)
                },
                recordCase("account archived before category disabled", accountMessage) {
                    val r = expense(); val f = form(r).copy(accountId = archivedAccount(), categoryId = disabledCategory())
                    must("the account row refuses the input", accountRefused(f, r.id)); must("the category row would refuse the input", categoryRefused(f, r.id))
                    save(f, r.id)
                },
                recordCase("category disabled before card archived", categoryMessage) {
                    val r = expense(); val f = withArchivedCard(form(r)).copy(categoryId = disabledCategory())
                    must("the category row refuses the input", categoryRefused(f, r.id)); must("the card row would refuse the input", cardRefused(f, r.id))
                    save(f, r.id)
                },
                recordCase("card archived before store disabled", cardMessage) {
                    val r = expense(); val f = withArchivedCard(form(r)).copy(storeId = disabledStore())
                    must("the card row refuses the input", cardRefused(f, r.id)); must("the store row would refuse the input", storeRefused(f, r.id))
                    save(f, r.id)
                },
                recordCase("store disabled before minimum balance", storeMessage) {
                    val r = expense(); val f = form(r).copy(amountText = "2600", storeId = disabledStore())
                    must("the store row refuses the input", storeRefused(f, r.id)); must("the minimum balance dialog would show", minimumShown(f, r.id))
                    save(f, r.id)
                },
                recordCase("minimum balance before reminder", SaveOutcome.ConfirmMinimum(emptyList())) {
                    val r = expense(); reconcileLow(); val f = form(r).copy(amountText = "2600")
                    must("the minimum balance dialog shows", minimumShown(f, r.id)); must("the reminder would show", reminderShown(f, r.id))
                    save(f, r.id).let { if (isMinimum(it)) SaveOutcome.ConfirmMinimum(emptyList()) else it }
                },
                recordCase("reminder before write", SaveOutcome.ConfirmReconciled(emptyList())) {
                    val r = expense(); reconcileLow(); failNextWrite(); val f = form(r).copy(amountText = "600")
                    must("the reminder shows", reminderShown(f, r.id)); must("the write would fail", writeWouldFail())
                    save(f, r.id).let { if (isReminder(it)) SaveOutcome.ConfirmReconciled(emptyList()) else it }
                },
                // each check against the minimum balance block
                recordCase("validation before minimum balance", invalidMessage) {
                    val r = expense(); val f = form(r).copy(amountText = "2600", note = tooLongNote)
                    must("the validation refuses the input", invalid(f)); must("the minimum balance dialog would show", minimumShown(f, r.id))
                    save(f, r.id)
                },
                recordCase("record gone before minimum balance", goneMessage) {
                    val r = expense(); val f = form(r).copy(amountText = "2600"); gone(r)
                    must("the record is gone", isGone(r.id)); must("the minimum balance dialog would show", minimumShown(f, r.id))
                    save(f, r.id)
                },
                recordCase("account archived before minimum balance", accountMessage) {
                    val r = expense(); val f = form(r).copy(amountText = "2600", accountId = archivedAccount())
                    must("the account row refuses the input", accountRefused(f, r.id)); must("the minimum balance dialog would show", minimumShown(f, r.id))
                    save(f, r.id)
                },
                recordCase("category disabled before minimum balance", categoryMessage) {
                    val r = expense(); val f = form(r).copy(amountText = "2600", categoryId = disabledCategory())
                    must("the category row refuses the input", categoryRefused(f, r.id)); must("the minimum balance dialog would show", minimumShown(f, r.id))
                    save(f, r.id)
                },
                recordCase("card archived before minimum balance", cardMessage) {
                    // A card record has no effect on an account: an income of 2,000 that becomes a card refund lowers 低餘額 from 1,500 to -500.
                    val r = w.income(low, 2_000, day(2026, 10, 10)); w.expense(low, 3_500, day(2026, 10, 11))
                    val f = withArchivedCard(form(r))
                    must("the card row refuses the input", cardRefused(f, r.id)); must("the minimum balance dialog would show", minimumShown(f, r.id))
                    save(f, r.id)
                },
            ),
        )
    }

    @Test
    fun eachCheckOfTheRecordSaveRunsAgainAfterSaveAnywayOfEitherDialog() {
        assertOrder(
            listOf(
                // after 仍要儲存 of the minimum balance dialog (the amount of 2,600 still breaks the minimum balance)
                recordCase("record gone after the minimum balance dialog", goneMessage) {
                    // The own category of the record is disabled: without the row of the gone record, the category row would stop the save.
                    val r = expense(); val f = form(r).copy(amountText = "2600")
                    must("the minimum balance dialog showed", minimumShown(f, r.id))
                    disableOwnCategory(); gone(r)
                    must("the record is gone", isGone(r.id)); must("the category row would refuse the input", categoryRefused(f, r.id))
                    save(f, r.id, minimumConfirmed = true)
                },
                recordCase("account archived after the minimum balance dialog", accountMessage) {
                    val r = expense(); val f = form(r).copy(amountText = "2600", accountId = archivedAccount())
                    must("the minimum balance dialog showed", minimumShown(f, r.id)); must("the account row refuses the input", accountRefused(f, r.id))
                    save(f, r.id, minimumConfirmed = true)
                },
                recordCase("category disabled after the minimum balance dialog", categoryMessage) {
                    val r = expense(); val f = form(r).copy(amountText = "2600", categoryId = disabledCategory())
                    must("the minimum balance dialog showed", minimumShown(f, r.id)); must("the category row refuses the input", categoryRefused(f, r.id))
                    save(f, r.id, minimumConfirmed = true)
                },
                recordCase("card archived after the minimum balance dialog", cardMessage) {
                    val r = w.income(low, 2_000, day(2026, 10, 10)); w.expense(low, 3_500, day(2026, 10, 11))
                    val f = withArchivedCard(form(r))
                    must("the minimum balance dialog showed", minimumShown(f, r.id)); must("the card row refuses the input", cardRefused(f, r.id))
                    save(f, r.id, minimumConfirmed = true)
                },
                recordCase("store disabled after the minimum balance dialog", storeMessage) {
                    val r = expense(); val f = form(r).copy(amountText = "2600", storeId = disabledStore())
                    must("the minimum balance dialog showed", minimumShown(f, r.id)); must("the store row refuses the input", storeRefused(f, r.id))
                    save(f, r.id, minimumConfirmed = true)
                },
                recordCase("reminder after the minimum balance dialog", SaveOutcome.ConfirmReconciled(emptyList())) {
                    val r = expense(); reconcileLow(); val f = form(r).copy(amountText = "2600")
                    must("the minimum balance dialog showed", minimumShown(f, r.id)); must("the reminder shows", reminderShown(f, r.id))
                    save(f, r.id, minimumConfirmed = true).let { if (isReminder(it)) SaveOutcome.ConfirmReconciled(emptyList()) else it }
                },
                // after 仍要儲存 of the reminder (低餘額 reconciled for 2026/10): the reminder shows for the input first, then the object turns invalid
                recordCase("record gone after the reminder", goneMessage) {
                    val r = expense(); reconcileLow(); val f = form(r).copy(amountText = "600")
                    must("the reminder showed", reminderShown(f, r.id))
                    disableOwnCategory(); gone(r)
                    must("the record is gone", isGone(r.id)); must("the category row would refuse the input", categoryRefused(f, r.id))
                    save(f, r.id, reconciledConfirmed = true)
                },
                recordCase("account archived after the reminder", accountMessage) {
                    val r = expense(); reconcileLow(); val account = newAccount(); val f = form(r).copy(accountId = account.id)
                    must("the reminder showed", reminderShown(f, r.id))
                    w.archive(account)
                    must("the account row refuses the input", accountRefused(f, r.id))
                    save(f, r.id, reconciledConfirmed = true)
                },
                recordCase("category disabled after the reminder", categoryMessage) {
                    val r = expense(); reconcileLow(); val category = newCategory(); val f = form(r).copy(categoryId = category)
                    must("the reminder showed", reminderShown(f, r.id))
                    w.categories.disable(category)
                    must("the category row refuses the input", categoryRefused(f, r.id))
                    save(f, r.id, reconciledConfirmed = true)
                },
                recordCase("card archived after the reminder", cardMessage) {
                    val r = expense(); reconcileLow(); val (f, card) = withCard(form(r))
                    must("the reminder showed", reminderShown(f, r.id))
                    w.archive(card)
                    must("the card row refuses the input", cardRefused(f, r.id))
                    save(f, r.id, reconciledConfirmed = true)
                },
                recordCase("store disabled after the reminder", storeMessage) {
                    val r = expense(); reconcileLow(); val store = newStore(); val f = form(r).copy(storeId = store)
                    must("the reminder showed", reminderShown(f, r.id))
                    stores.disable(store)
                    must("the store row refuses the input", storeRefused(f, r.id))
                    save(f, r.id, reconciledConfirmed = true)
                },
                recordCase("minimum balance after the reminder", SaveOutcome.ConfirmMinimum(emptyList())) {
                    val r = expense(); reconcileLow(); val f = form(r).copy(amountText = "2600")
                    must("the reminder showed", reminderShown(f, r.id)); must("the minimum balance dialog shows", minimumShown(f, r.id))
                    save(f, r.id, reconciledConfirmed = true).let { if (isMinimum(it)) SaveOutcome.ConfirmMinimum(emptyList()) else it }
                },
            ),
        )
    }

    @Test
    fun eachCheckOfTheRecordDeleteComesBeforeTheNextCheckAndRunsAgainAfterDeleteAnyway() {
        val goneDelete = DeleteOutcome.GoBack("刪除失敗，此紀錄已不存在。")
        fun case(name: String, expected: DeleteOutcome, block: RecordOrderWorld.() -> DeleteOutcome) =
            OrderCase(name, expected) {
                val world = RecordOrderWorld(refusal = expected is DeleteOutcome.GoBack)
                val outcome = world.block()
                world.assertTheStatusIsKeptWhenARefusalIsExpected()
                outcome
            }
        assertOrder(
            listOf(
                case("reminder before write", DeleteOutcome.ConfirmReconciled(emptyList())) {
                    val r = expense(); reconcileLow(); failStatusWrite()
                    must("the reminder shows", deleteReminderShown(r.id)); must("the write would fail", statusWriteWouldFail())
                    delete(r.id).let { if (it is DeleteOutcome.ConfirmReconciled) DeleteOutcome.ConfirmReconciled(emptyList()) else it }
                },
                case("record gone after the reminder", goneDelete) {
                    val r = expense(); reconcileLow()
                    must("the reminder showed", deleteReminderShown(r.id))
                    gone(r)
                    must("the record is gone", isGone(r.id))
                    delete(r.id, reconciledConfirmed = true)
                },
            ),
        )
    }

    /** A world for one case of the payment form: 卡A is bound to 低餘額 (TWD, initial 3,000, minimum balance 1,000). */
    private class PaymentOrderWorld(private val refusal: Boolean = false) {
        val w = ReconciliationWorld()
        val low = w.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val card = w.card(low, "卡A")
        val october20 = day(2026, 10, 20)

        private fun model(entry: PaymentFormEntry) = PaymentFormModel(
            w.payments, w.cards, w.accounts, w.unpaid, w.balances, { w.today }, entry, reconciliation = w.reconciliation,
        )

        /** A payment of 500 from 低餘額 on 2026/10/10: the balance is 2,500, and an amount of 2,600 takes it to 400. */
        fun payment(): CardPayment = w.pay(card, 500, day(2026, 10, 10), low)

        fun save(
            entry: PaymentFormEntry,
            amount: Long,
            accountId: String = low.id,
            minimumConfirmed: Boolean = false,
            reconciledConfirmed: Boolean = false,
        ): PaymentSaveOutcome = reconcileWhenARefusalIsExpectedThen {
            model(entry).performSave(
                PaymentSaveRequest(PaymentForm(amount.toString(), october20, accountId, ""), entry, amount, minimumConfirmed, reconciledConfirmed),
            )
        }

        fun add(amount: Long, accountId: String = low.id, minimumConfirmed: Boolean = false, reconciledConfirmed: Boolean = false) =
            save(PaymentFormEntry.Add(card.id), amount, accountId, minimumConfirmed, reconciledConfirmed)

        fun edit(payment: CardPayment, amount: Long, accountId: String = low.id, minimumConfirmed: Boolean = false, reconciledConfirmed: Boolean = false) =
            save(PaymentFormEntry.Edit(payment.id), amount, accountId, minimumConfirmed, reconciledConfirmed)

        /** The payment is deleted from the repository after the form was opened on it. */
        fun vanish(payment: CardPayment) {
            w.paymentRepo.delete(payment.id)
        }

        fun delete(id: String, reconciledConfirmed: Boolean = false): PaymentDeleteOutcome =
            reconcileWhenARefusalIsExpectedThen { model(PaymentFormEntry.Edit(id)).performDelete(id, reconciledConfirmed) }

        /**
         * A case that expects a refusal has 卡A and 低餘額 reconciled for 2026/10 when it saves or deletes, so that the reminder would show if
         * the refusal did not come first. Any other case reconciles nothing.
         */
        private fun reconcileWhenARefusalIsExpected() {
            val october = month(2026, 10)
            if (!refusal) return
            if (w.cards.get(card.id)?.archived != true && w.status(card, october) != ReconciliationStatus.RECONCILED) w.reconcile(card, october)
            if (w.status(low, october) != ReconciliationStatus.RECONCILED) w.reconcile(low, october)
        }

        private fun <T> reconcileWhenARefusalIsExpectedThen(run: () -> T): T {
            reconcileWhenARefusalIsExpected()
            return run()
        }

        /** The assertion step of a case that expects a refusal: 卡A and 低餘額 are still 已對帳 after the refusal. */
        fun assertTheStatusIsKeptWhenARefusalIsExpected() {
            if (!refusal) return
            val october = month(2026, 10)
            assertEquals(ReconciliationStatus.RECONCILED, w.status(card, october), "the status of 卡A after the refusal")
            assertEquals(ReconciliationStatus.RECONCILED, w.status(low, october), "the status of 低餘額 after the refusal")
        }

        fun reconcileCard() = w.reconcile(card, month(2026, 10))

        /** An archived card takes no reconciliation, so a case that expects a refusal reconciles its objects before the card is archived. */
        fun reconcileWhenARefusalIsExpectedThenArchiveCard() {
            reconcileWhenARefusalIsExpected()
            w.archive(card)
        }

        /** 封存戶 (initial 3,000, minimum balance 1,000), archived: a payment of 2,600 from it takes it to 400. */
        fun archivedAccount(): String {
            val account = w.accounts.create("封存戶", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
            w.archive(account)
            return account.id
        }

        fun failStatusWrite() {
            w.entryRepo.failOnSave = true
        }

        // The conditions of the cases, asked of the data and the services, not of the model that the case tests.
        fun isGone(payment: CardPayment): Boolean = w.paymentRepo.get(payment.id) == null

        /** The card row applies to an add only: the card is archived and [original] is null. */
        fun cardRefused(original: CardPayment?): Boolean = original == null && w.cards.get(card.id)?.archived == true

        fun accountRefused(accountId: String, original: CardPayment?): Boolean =
            w.accounts.get(accountId)?.archived == true && accountId != original?.accountId

        fun minimumShown(original: CardPayment?, accountId: String, amount: Long): Boolean =
            w.balances.minimumBalanceBreachesOfPayment(original, accountId, amount).isNotEmpty()

        fun reminderShown(original: CardPayment?, accountId: String, amount: Long): Boolean {
            val after = CardPayment(original?.id.orEmpty(), card.id, amount, october20, accountId, "", createdOrder = 0, savedAt = 0)
            return w.reconciliation.reconciledByPayments(listOfNotNull(original, after)).isNotEmpty()
        }

        fun deleteReminderShown(payment: CardPayment): Boolean = w.reconciliation.reconciledByPayments(listOf(payment)).isNotEmpty()

        fun statusWriteWouldFail(): Boolean = w.entryRepo.failOnSave
    }

    @Test
    fun eachCheckOfThePaymentSaveComesBeforeTheNextCheckAndBeforeBothDialogsAndRunsAgainAfterSaveAnyway() {
        val gone = PaymentSaveOutcome.GoBack("儲存失敗，此繳款已不存在。", PaymentFormOrigin.CardPage)
        val cardArchived = PaymentSaveOutcome.GoBack("儲存失敗，此信用卡(卡A)已封存，無法繳款。", PaymentFormOrigin.CardPage)
        val accountArchived = PaymentSaveOutcome.Stay("儲存失敗，帳戶(封存戶)已封存，請重新選擇。", setOf(PaymentField.Account))
        val minimum = PaymentSaveOutcome.ConfirmMinimum(emptyList())
        val reminder = PaymentSaveOutcome.ConfirmReconciled(emptyList())
        fun PaymentSaveOutcome.kind() = when (this) {
            is PaymentSaveOutcome.ConfirmMinimum -> minimum
            is PaymentSaveOutcome.ConfirmReconciled -> reminder
            else -> this
        }
        fun case(name: String, expected: PaymentSaveOutcome, block: PaymentOrderWorld.() -> PaymentSaveOutcome) =
            OrderCase(name, expected) {
                val world = PaymentOrderWorld(refusal = expected is PaymentSaveOutcome.Stay || expected is PaymentSaveOutcome.GoBack)
                val outcome = world.block()
                world.assertTheStatusIsKeptWhenARefusalIsExpected()
                outcome.kind()
            }
        assertOrder(
            listOf(
                // adjacent pairs (the card row is only for an add, the gone row only for an edit: they never hold together)
                case("payment gone before deduct account archived", gone) {
                    val p = payment(); vanish(p); val a = archivedAccount()
                    must("the payment is gone", isGone(p)); must("the account row would refuse the input", accountRefused(a, null))
                    edit(p, 500, a)
                },
                case("card archived before deduct account archived", cardArchived) {
                    val a = archivedAccount(); reconcileWhenARefusalIsExpectedThenArchiveCard()
                    must("the card row refuses the input", cardRefused(null)); must("the account row would refuse the input", accountRefused(a, null))
                    add(500, a)
                },
                case("deduct account archived before minimum balance", accountArchived) {
                    val a = archivedAccount()
                    must("the account row refuses the input", accountRefused(a, null)); must("the minimum balance dialog would show", minimumShown(null, a, 2_600))
                    add(2_600, a)
                },
                case("minimum balance before reminder", minimum) {
                    reconcileCard()
                    must("the minimum balance dialog shows", minimumShown(null, low.id, 2_600)); must("the reminder would show", reminderShown(null, low.id, 2_600))
                    add(2_600)
                },
                case("reminder before write", reminder) {
                    reconcileCard(); failStatusWrite()
                    must("the reminder shows", reminderShown(null, low.id, 500)); must("the write would fail", statusWriteWouldFail())
                    add(500)
                },
                // each check against the minimum balance block
                case("payment gone before minimum balance", gone) {
                    val p = payment(); vanish(p)
                    must("the payment is gone", isGone(p)); must("the minimum balance dialog would show", minimumShown(null, low.id, 2_600))
                    edit(p, 2_600)
                },
                case("card archived before minimum balance", cardArchived) {
                    reconcileWhenARefusalIsExpectedThenArchiveCard()
                    must("the card row refuses the input", cardRefused(null)); must("the minimum balance dialog would show", minimumShown(null, low.id, 2_600))
                    add(2_600)
                },
                // each check against the reminder block (the reminder lines of an edit of a payment that is gone are those of an add)
                case("payment gone before the reminder of the deduct account", gone) {
                    val p = payment(); w.reconcile(low, month(2026, 10)); vanish(p)
                    must("the payment is gone", isGone(p)); must("the reminder would show", reminderShown(null, low.id, 500))
                    edit(p, 500)
                },
                case("card archived before reminder", cardArchived) {
                    reconcileCard(); reconcileWhenARefusalIsExpectedThenArchiveCard()
                    must("the card row refuses the input", cardRefused(null)); must("the reminder would show", reminderShown(null, low.id, 500))
                    add(500)
                },
                case("deduct account archived before reminder", accountArchived) {
                    reconcileCard(); val a = archivedAccount()
                    must("the account row refuses the input", accountRefused(a, null)); must("the reminder would show", reminderShown(null, a, 500))
                    add(500, a)
                },
                // after 仍要儲存 of the minimum balance dialog
                case("payment gone after the minimum balance dialog", gone) {
                    val p = payment()
                    must("the minimum balance dialog showed", minimumShown(p, low.id, 2_600))
                    vanish(p)
                    must("the payment is gone", isGone(p))
                    edit(p, 2_600, minimumConfirmed = true)
                },
                case("card archived after the minimum balance dialog", cardArchived) {
                    reconcileWhenARefusalIsExpectedThenArchiveCard()
                    must("the minimum balance dialog showed", minimumShown(null, low.id, 2_600)); must("the card row refuses the input", cardRefused(null))
                    add(2_600, minimumConfirmed = true)
                },
                case("deduct account archived after the minimum balance dialog", accountArchived) {
                    val a = archivedAccount()
                    must("the minimum balance dialog showed", minimumShown(null, a, 2_600)); must("the account row refuses the input", accountRefused(a, null))
                    add(2_600, a, minimumConfirmed = true)
                },
                case("reminder after the minimum balance dialog", reminder) {
                    reconcileCard()
                    must("the minimum balance dialog showed", minimumShown(null, low.id, 2_600)); must("the reminder shows", reminderShown(null, low.id, 2_600))
                    add(2_600, minimumConfirmed = true)
                },
                // after 仍要儲存 of the reminder: the reminder shows for the stored payment first, then the payment is gone
                case("payment gone after the reminder", gone) {
                    val p = payment(); reconcileCard()
                    must("the reminder showed", reminderShown(p, low.id, 500))
                    vanish(p)
                    must("the payment is gone", isGone(p))
                    edit(p, 500, reconciledConfirmed = true)
                },
                case("card archived after the reminder", cardArchived) {
                    reconcileCard(); reconcileWhenARefusalIsExpectedThenArchiveCard()
                    must("the reminder showed", reminderShown(null, low.id, 500)); must("the card row refuses the input", cardRefused(null))
                    add(500, reconciledConfirmed = true)
                },
                case("deduct account archived after the reminder", accountArchived) {
                    reconcileCard(); val a = archivedAccount()
                    must("the reminder showed", reminderShown(null, a, 500)); must("the account row refuses the input", accountRefused(a, null))
                    add(500, a, reconciledConfirmed = true)
                },
                case("minimum balance after the reminder", minimum) {
                    reconcileCard()
                    must("the reminder showed", reminderShown(null, low.id, 2_600)); must("the minimum balance dialog shows", minimumShown(null, low.id, 2_600))
                    add(2_600, reconciledConfirmed = true)
                },
                // the checks of the service again after one dialog while the other dialog would also show: the check decides, not the dialog
                case("card archived after the minimum balance dialog, before the reminder", cardArchived) {
                    reconcileCard(); reconcileWhenARefusalIsExpectedThenArchiveCard()
                    must("the minimum balance dialog showed", minimumShown(null, low.id, 2_600)); must("the reminder would show", reminderShown(null, low.id, 2_600))
                    must("the card row refuses the input", cardRefused(null))
                    add(2_600, minimumConfirmed = true)
                },
                case("deduct account archived after the minimum balance dialog, before the reminder", accountArchived) {
                    reconcileCard(); val a = archivedAccount()
                    must("the minimum balance dialog showed", minimumShown(null, a, 2_600)); must("the reminder would show", reminderShown(null, a, 2_600))
                    must("the account row refuses the input", accountRefused(a, null))
                    add(2_600, a, minimumConfirmed = true)
                },
                case("card archived after the reminder, before the minimum balance dialog", cardArchived) {
                    reconcileCard(); reconcileWhenARefusalIsExpectedThenArchiveCard()
                    must("the reminder showed", reminderShown(null, low.id, 2_600)); must("the minimum balance dialog would show", minimumShown(null, low.id, 2_600))
                    must("the card row refuses the input", cardRefused(null))
                    add(2_600, reconciledConfirmed = true)
                },
                case("deduct account archived after the reminder, before the minimum balance dialog", accountArchived) {
                    reconcileCard(); val a = archivedAccount()
                    must("the reminder showed", reminderShown(null, a, 2_600)); must("the minimum balance dialog would show", minimumShown(null, a, 2_600))
                    must("the account row refuses the input", accountRefused(a, null))
                    add(2_600, a, reconciledConfirmed = true)
                },
            ),
        )
    }

    @Test
    fun eachCheckOfThePaymentDeleteComesBeforeTheNextCheckAndRunsAgainAfterDeleteAnyway() {
        val gone = PaymentDeleteOutcome.GoBack("刪除失敗，此繳款已不存在。", PaymentFormOrigin.CardPage)
        val reminder = PaymentDeleteOutcome.ConfirmReconciled(emptyList())
        fun case(name: String, expected: PaymentDeleteOutcome, block: PaymentOrderWorld.() -> PaymentDeleteOutcome) =
            OrderCase(name, expected) {
                val world = PaymentOrderWorld(refusal = expected is PaymentDeleteOutcome.GoBack)
                val outcome = world.block()
                world.assertTheStatusIsKeptWhenARefusalIsExpected()
                if (outcome is PaymentDeleteOutcome.ConfirmReconciled) reminder else outcome
            }
        assertOrder(
            listOf(
                case("reminder before write", reminder) {
                    val p = payment(); reconcileCard(); failStatusWrite()
                    must("the reminder shows", deleteReminderShown(p)); must("the write would fail", statusWriteWouldFail())
                    delete(p.id)
                },
                case("payment gone after the reminder", gone) {
                    val p = payment(); reconcileCard()
                    must("the reminder showed", deleteReminderShown(p))
                    vanish(p)
                    must("the payment is gone", isGone(p))
                    delete(p.id, reconciledConfirmed = true)
                },
            ),
        )
    }

    // ---- 已對帳月份提醒 Dialog 情境 (儲存) ----

    @Test
    fun backOnTheReminderOfASaveClosesItKeepsTheFormAndSavesNothing() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 10))
        save(m)
        val formBefore = m.state.form

        m.tapReconciledBack()

        assertNull(m.view().reconciledDialog)
        assertEquals(formBefore, m.state.form)
        assertFalse(m.state.saving)
        assertEquals(day(2026, 10, 10), stored(record)?.date)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun theFormTakesInputAgainAfterBackOnTheReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 10))
        save(m)
        m.tapReconciledBack()

        m.setAmount("900")

        assertEquals("900", m.state.form.amountText)
    }

    @Test
    fun saveAnywayOnTheReminderSavesAndTheMonthBecomesNotReconciledWithItsActualAmountAndDateKept() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val before = world.rowOf(bank, october)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 10))
        save(m)

        val outcome = saveAnywayReconciled(m)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), outcome)
        assertEquals(day(2026, 11, 10), stored(record)?.date)
        val after = world.rowOf(bank, october)
        assertEquals(ReconciliationStatus.UNRECONCILED, after.status)
        assertEquals(before.actualAmount, after.actualAmount)
        assertEquals(before.reconcileDate, after.reconcileDate)
    }

    @Test
    fun saveAnywayOnTheReminderOfAnAddSavesTheRecordWithoutAskingASecondTime() {
        world.expense(bank, 100, day(2026, 10, 2))
        world.reconcile(bank, october)
        val m = opened()
        m.setDate(day(2026, 10, 20))
        m.setAmount("300")
        m.selectAccount(bank.id)
        m.selectCategory(world.food.id)
        save(m)

        val outcome = saveAnywayReconciled(m)

        assertEquals(SaveOutcome.Saved("新增成功，紀錄已儲存。"), outcome)
        assertEquals(2, world.transactionRepo.getAll().size)
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(bank))
    }

    @Test
    fun theRequestOfSaveAnywayCarriesTheConfirmationSoThatTheSaveAsksNoSecondTime() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        val request = assertNotNull(m.tapReconciledSaveAnyway())

        val outcome = m.performSave(request)

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), outcome)
    }

    @Test
    fun theSaveAfterBackAsksForTheReminderAgain() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        m.tapReconciledBack()

        assertEquals(listOf("活存：2026/10"), lines(save(m)))
    }

    @Test
    fun theSaveAfterBackOfAReminderThatFollowedTheMinimumBalanceDialogAsksTheMinimumBalanceAgain() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val record = world.expense(low, 500, day(2026, 10, 10))
        world.reconcile(low, october)
        val m = opened(record.id)
        m.setAmount("2600")
        save(m)
        saveAnywayMinimum(m)
        m.tapReconciledBack()

        assertIs<SaveOutcome.ConfirmMinimum>(save(m))
    }

    @Test
    fun saveAnywayClosesTheReminderAndCoversTheFormWithTheSavingMask() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)

        assertNotNull(m.tapReconciledSaveAnyway())

        assertNull(m.view().reconciledDialog)
        assertTrue(m.state.saving)
        assertNull(m.state.saveError)
    }

    @Test
    fun aRecordThatARuleGeneratedAsksLikeAnyOtherRecordWhenTheUserEditsIt() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.transactionRepo.save(record.copy(recurring = true))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")

        assertEquals(listOf("活存：2026/10"), lines(save(m)))
    }

    @Test
    fun aFailedWriteAfterSaveAnywayKeepsTheStatusTheFormAndTheMessage() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        world.flakyTransactions.failNextSave = true

        val outcome = saveAnywayReconciled(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
        assertEquals("儲存失敗，請重新操作。", m.state.saveError)
        assertEquals("600", m.state.form.amountText)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
        assertEquals(500, stored(record)?.amount)
        assertNull(m.view().reconciledDialog)
    }

    @Test
    fun aRetryAfterAFailedWriteAsksForTheReminderAgainAndThenSaves() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        world.flakyTransactions.failNextSave = true
        saveAnywayReconciled(m)

        assertEquals(listOf("活存：2026/10"), lines(save(m)))
        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), saveAnywayReconciled(m))
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(bank))
    }

    @Test
    fun aFailedStatusWriteRollsTheRecordBackAndKeepsTheMonthReconciled() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        world.entryRepo.failOnSave = true

        val outcome = saveAnywayReconciled(m)

        assertEquals(SaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
        assertEquals(500, stored(record)?.amount)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aFailedRecordWriteAfterSaveAnywayEndsTheMaskDrawsTheMessageAndShowsNoReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val rowBefore = world.rowOf(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        world.flakyTransactions.failNextSave = true

        saveAnywayReconciled(m)

        val view = m.view()
        assertFalse(view.saving, "the mask is gone")
        assertEquals(RecordBanner("儲存失敗，請重新操作。", null), view.banner)
        assertNull(view.reconciledDialog)
        assertEquals("600", view.form.amountText, "the form keeps its input")
        assertNull(m.tapReconciledSaveAnyway(), "no reminder is open to confirm again")
        assertEquals(500, stored(record)?.amount)
        assertEquals(rowBefore, world.rowOf(bank, october), "nothing more is written")
    }

    @Test
    fun aFailedStatusWriteAfterSaveAnywayEndsTheMaskDrawsTheMessageAndShowsNoReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val rowBefore = world.rowOf(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        world.entryRepo.failOnSave = true

        saveAnywayReconciled(m)

        val view = m.view()
        assertFalse(view.saving, "the mask is gone")
        assertEquals(RecordBanner("儲存失敗，請重新操作。", null), view.banner)
        assertNull(view.reconciledDialog)
        assertEquals("600", view.form.amountText, "the form keeps its input")
        assertNull(m.tapReconciledSaveAnyway(), "no reminder is open to confirm again")
        assertEquals(500, stored(record)?.amount)
        assertEquals(rowBefore, world.rowOf(bank, october), "nothing more is written")
    }

    // ---- the state of the form while the reminder is open ----

    private fun openedWithTheReminderOfASave(): RecordFormModel {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        return m
    }

    @Test
    fun whileTheReminderIsOpenTheFormTakesNoEdit() {
        val m = openedWithTheReminderOfASave()

        m.setAmount("999")

        assertEquals("600", m.state.form.amountText)
    }

    @Test
    fun whileTheReminderIsOpenTheFormTakesNoCancel() {
        val m = openedWithTheReminderOfASave()

        val result = m.tapCancel()

        assertEquals(FormCancelResult.Ignored, result)
    }

    @Test
    fun whileTheReminderIsOpenTheFormTakesNoSave() {
        val m = openedWithTheReminderOfASave()

        val request = m.beginSave()

        assertNull(request)
    }

    @Test
    fun whileTheReminderIsOpenTheFormTakesNoDelete() {
        val m = openedWithTheReminderOfASave()

        val started = m.tapDelete()

        assertFalse(started)
    }

    @Test
    fun whileTheReminderIsOpenTheMinimumBalanceDialogTakesNoSaveAnyway() {
        val m = openedWithTheReminderOfASave()

        val request = m.tapSaveAnyway()

        assertNull(request)
    }

    @Test
    fun saveAnywayStartsOneSaveOnlyAndTheSecondTapStartsNothing() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)

        assertNotNull(m.tapReconciledSaveAnyway())

        assertNull(m.tapReconciledSaveAnyway())
        assertTrue(m.state.saving)
    }

    @Test
    fun theButtonsOfTheReminderDoNothingWhenItIsNotOpen() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        val m = opened(record.id)

        assertNull(m.tapReconciledSaveAnyway())
        assertNull(m.tapReconciledDeleteAnyway())
        m.tapReconciledBack()

        assertNull(m.view().reconciledDialog)
    }

    @Test
    fun theReminderOfASaveHasNoDeleteAnywayAndTheReminderOfADeleteHasNoSaveAnyway() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("600")
        save(m)
        assertNull(m.tapReconciledDeleteAnyway())
        m.tapReconciledBack()

        deleteOf(m)

        assertNull(m.tapReconciledSaveAnyway())
    }

    @Test
    fun aFormWithoutTheReconciliationNeverShowsTheReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id, withService = false)
        m.setAmount("600")

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), save(m))
    }

    // ---- 刪除 Dialog 情境 of the record form ----

    @Test
    fun aDeleteInAReconciledMonthShowsTheReminderAndTheDeleteDialogStaysOpenWithTheRecordKept() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)

        val outcome = deleteOf(m)

        assertEquals(listOf("活存：2026/10"), deleteLines(outcome))
        val delete = assertNotNull(m.view().deleteDialog)
        assertFalse(delete.deleting)
        assertNull(delete.error)
        assertNotNull(m.view().reconciledDialog)
        assertNotNull(stored(record))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun backOnTheReminderOfADeleteGoesBackToTheDeleteDialogAndTheRecordIsKept() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        deleteOf(m)

        m.tapReconciledBack()

        assertNull(m.view().reconciledDialog)
        val delete = assertNotNull(m.view().deleteDialog)
        assertFalse(delete.deleting)
        assertNull(delete.error)
        assertEquals(DELETE_BODY_OF_A_PLAIN_RECORD, delete.body)
        assertNotNull(stored(record))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun theConfirmOfTheDeleteDialogAfterBackShowsTheReminderAgain() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        deleteOf(m)
        m.tapReconciledBack()

        val outcome = m.finishDelete(m.performDelete(assertNotNull(m.beginDelete())))

        assertEquals(listOf("活存：2026/10"), deleteLines(outcome))
    }

    @Test
    fun theCancelOfTheDeleteDialogAfterBackClosesItAndKeepsTheRecord() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        deleteOf(m)
        m.tapReconciledBack()

        assertTrue(m.cancelDelete())

        assertNull(m.view().deleteDialog)
        assertNotNull(stored(record))
    }

    @Test
    fun deleteAnywayClosesTheReminderAndTheDeleteDialogShowsTheDeleteInProgress() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        deleteOf(m)

        val id = m.tapReconciledDeleteAnyway()

        assertEquals(record.id, id)
        assertNull(m.view().reconciledDialog)
        assertTrue(assertNotNull(m.view().deleteDialog).deleting)
    }

    @Test
    fun deleteAnywayDeletesTheRecordAndTheMonthBecomesNotReconciled() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        deleteOf(m)
        val id = assertNotNull(m.tapReconciledDeleteAnyway())

        val outcome = m.finishDelete(m.performDelete(id, reconciledConfirmed = true))

        assertEquals(DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。"), outcome)
        assertNull(stored(record))
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(bank))
        assertNull(m.view().deleteDialog)
    }

    @Test
    fun theDeleteAfterDeleteAnywayAsksNoSecondReminder() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        deleteOf(m)

        assertEquals(DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。"), deleteAnyway(m))
    }

    @Test
    fun aDeleteInAMonthThatIsNotReconciledDeletesAtOnce() {
        val record = world.expense(bank, 500, day(2026, 11, 3))
        world.reconcile(bank, october)
        val m = opened(record.id)

        assertEquals(DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。"), deleteOf(m))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aRecordThatIsGoneIsReportedBeforeTheReminderOfADelete() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        world.transactionRepo.delete(record.id)

        assertEquals(DeleteOutcome.GoBack("刪除失敗，此紀錄已不存在。"), deleteOf(m))
        assertNull(m.view().reconciledDialog)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aFailedWriteOfADeleteKeepsTheDialogOpenTheRecordAndTheStatus() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        deleteOf(m)
        world.entryRepo.failOnSave = true

        val outcome = deleteAnyway(m)

        assertEquals(DeleteOutcome.Failed("刪除失敗，請重新操作。"), outcome)
        val delete = assertNotNull(m.view().deleteDialog)
        assertEquals("刪除失敗，請重新操作。", delete.error)
        assertFalse(delete.deleting)
        assertNull(m.view().reconciledDialog)
        assertNotNull(stored(record))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aRetryAfterAFailedDeleteAsksForTheReminderAgainAndThenDeletes() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        deleteOf(m)
        world.entryRepo.failOnSave = true
        deleteAnyway(m)
        world.entryRepo.failOnSave = false

        assertEquals(listOf("活存：2026/10"), deleteLines(m.finishDelete(m.performDelete(assertNotNull(m.beginDelete())))))
        assertEquals(DeleteOutcome.Deleted("刪除成功，紀錄已被刪除。"), deleteAnyway(m))
        assertNull(stored(record))
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(bank))
    }

    @Test
    fun whileTheDeleteReminderIsOpenTheDeleteDialogTakesNoCancelAndNoConfirm() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        deleteOf(m)

        assertFalse(m.cancelDelete())
        assertNull(m.beginDelete())
        assertNotNull(m.view().deleteDialog)
    }

    @Test
    fun deleteAnywayStartsOneDeleteOnlyAndTheSecondTapStartsNothing() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        world.reconcile(bank, october)
        val m = opened(record.id)
        deleteOf(m)

        assertNotNull(m.tapReconciledDeleteAnyway())

        assertNull(m.tapReconciledDeleteAnyway())
    }

    @Test
    fun theDeleteOfARecordThatIsAPostedCashRewardShowsNoReminderAndTheWriteRefusesIt() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        val purchase = world.cardExpense(card, 1_000, day(2026, 10, 10))
        world.reconcile(rewardAccount, october)
        val reward = world.transactionRepo.getAll().single { it.rewardForId == purchase.id }
        val m = opened(reward.id)

        assertEquals(DeleteOutcome.Failed("刪除失敗，請重新操作。"), deleteOf(m))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(rewardAccount))
    }

    // ---- cards (收支紀錄.md 已對帳月份的提醒, 每月對帳.md the table) ----

    @Test
    fun aCardExpenseListsTheCardOfTheCalendarMonthAndNotTheAccountOfTheRecord() {
        val card = world.card(bank, "卡A", closingDay = 5)
        val record = world.cardExpense(card, 1_000, day(2026, 10, 20))
        world.reconcile(card, october)
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("1200")

        assertEquals(listOf("卡A：2026/10"), lines(save(m)))
    }

    @Test
    fun aCardRefundListsTheCard() {
        val card = world.card(bank, "卡A")
        val record = world.cardRefund(card, 300, day(2026, 10, 20))
        world.reconcile(card, october)
        val m = opened(record.id)
        m.setAmount("400")

        assertEquals(listOf("卡A：2026/10"), lines(save(m)))
    }

    @Test
    fun aCardExpenseOfACardThatIsNotReconciledShowsNoReminderWhenOnlyTheBoundAccountIs() {
        val card = world.card(bank, "卡A")
        val record = world.cardExpense(card, 1_000, day(2026, 10, 20))
        world.reconcile(bank, october)
        val m = opened(record.id)
        m.setAmount("1200")

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), save(m))
    }

    @Test
    fun aCardExpenseWithACashRewardAlsoListsTheRewardAccount() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        val record = world.cardExpense(card, 1_000, day(2026, 10, 10))
        world.reconcile(card, october)
        world.reconcile(rewardAccount, october)
        val m = opened(record.id)
        m.setAmount("2000")

        assertEquals(listOf("卡A：2026/10", "回饋帳戶：2026/10"), lines(save(m)))
    }

    @Test
    fun anAddOfACardExpenseWithACashRewardListsTheRewardAccountOfTheNewReward() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        world.reconcile(rewardAccount, october)
        val m = opened()
        m.setDate(day(2026, 10, 12))
        m.setAmount("1000")
        m.selectAccount(bank.id)
        m.selectCategory(world.food.id)
        m.selectPaymentMethod(card.id)

        assertEquals(listOf("回饋帳戶：2026/10"), lines(save(m)))
    }

    @Test
    fun aCardExpenseWithAPointsRewardListsNoAccountForTheReward() {
        val points = world.points("點數")
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = points)
        val record = world.cardExpense(card, 1_000, day(2026, 10, 10))
        world.reconcile(card, october)
        val m = opened(record.id)
        m.setAmount("2000")

        assertEquals(listOf("卡A：2026/10"), lines(save(m)))
    }

    @Test
    fun aCardRefundWithoutARewardLeavesTheRewardAccountOutOfTheReminder() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        val refund = world.cardRefund(card, 500, day(2026, 10, 10))
        world.reconcile(rewardAccount, october)
        val m = opened(refund.id)
        m.setAmount("600")

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), save(m))
    }

    @Test
    fun anEditThatMovesACardExpenseToAnotherCardListsTheRewardAccountsOfBothCards() {
        val rewardA = world.cash("回饋甲", 0)
        val rewardB = world.cash("回饋乙", 0)
        val cardA = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardA)
        val cardB = world.card(bank, "卡B", closingDay = null, rewardRate = "2", rewardAccount = rewardB)
        val record = world.cardExpense(cardA, 1_000, day(2026, 10, 10))
        world.reconcile(rewardA, october)
        world.reconcile(rewardB, october)
        val m = opened(record.id)
        m.selectPaymentMethod(cardB.id)

        assertEquals(listOf("回饋乙：2026/10", "回饋甲：2026/10"), lines(save(m)))
    }

    @Test
    fun theDeleteOfACardExpenseWithACashRewardListsTheCardAndTheRewardAccount() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        val record = world.cardExpense(card, 1_000, day(2026, 10, 10))
        world.reconcile(card, october)
        world.reconcile(rewardAccount, october)
        val m = opened(record.id)

        assertEquals(listOf("卡A：2026/10", "回饋帳戶：2026/10"), deleteLines(deleteOf(m)))
    }

    @Test
    fun theDeleteOfACardRefundListsTheCard() {
        val card = world.card(bank, "卡A")
        val record = world.cardRefund(card, 300, day(2026, 10, 20))
        world.reconcile(card, october)
        val m = opened(record.id)

        assertEquals(listOf("卡A：2026/10"), deleteLines(deleteOf(m)))
    }

    @Test
    fun aCardMonthIsTheCalendarMonthOfTheRecordDateAndNotThePeriodOfTheClosingDay() {
        val card = world.card(bank, "卡A", closingDay = 5)
        val record = world.cardExpense(card, 1_000, day(2026, 10, 6))
        world.reconcile(card, november)
        val m = opened(record.id)
        m.setAmount("1100")

        assertEquals(SaveOutcome.Saved("儲存成功，紀錄已更新。"), save(m))
    }

    // ---- the service of the domain: the objects and months ----

    @Test
    fun aRecordOfAPointsAccountHasNoObjectToRemind() {
        val points = world.points("點數")
        val record = Transaction(
            id = "points-record", type = TransactionType.INCOME, date = day(2026, 10, 10), amount = 5, accountId = points.id,
            categoryId = world.salary.id, createdOrder = 1,
        )
        // Even an entry that says RECONCILED for the key of a points account lists nothing: a points account is never reconciled.
        world.entryRepo.save(
            ReconciliationEntry(ReconciliationKey(world.target(points), october), 0, ReconciliationStatus.RECONCILED, day(2026, 11, 5)),
        )

        assertEquals(emptyList(), world.reconciliation.reconciledByRecords(listOf(record)))
    }

    @Test
    fun aKeyThatTwoRecordsShareIsListedOnce() {
        val first = world.expense(bank, 100, day(2026, 10, 10))
        val second = world.expense(bank, 200, day(2026, 10, 12))
        world.reconcile(bank, october)

        val objects = world.reconciliation.reconciledByRecords(listOf(first, second))

        assertEquals(listOf("活存"), objects.map { it.name })
    }

    @Test
    fun theObjectsOfAnAccountAndACardOfOneNameComeAccountFirst() {
        val card = world.card(bank, "活存")
        val record = world.expense(bank, 100, day(2026, 10, 10))
        val cardRecord = world.cardExpense(card, 100, day(2026, 10, 10))
        world.reconcile(bank, october)
        world.reconcile(card, october)

        val objects = world.reconciliation.reconciledByRecords(listOf(cardRecord, record))

        assertEquals(listOf("活存", "活存"), objects.map { it.name })
        assertEquals(listOf(false, true), objects.map { it.key.target is com.accountingapp.domain.reconciliation.ReconciliationTarget.OfCard })
    }

    @Test
    fun theRecordsOfASaveAreTheRecordBeforeAndAfterWithTheCashRewardBeforeAndAfter() {
        val rewardA = world.cash("回饋甲", 0)
        val rewardB = world.cash("回饋乙", 0)
        val cardA = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardA)
        val cardB = world.card(bank, "卡B", closingDay = null, rewardRate = "2", rewardAccount = rewardB)
        val record = world.cardExpense(cardA, 1_000, day(2026, 10, 10))

        val affected = world.transactions.recordsAffectedBySave(
            record.id, world.draftOf(record).copy(cardId = cardB.id, date = day(2026, 11, 2)),
        )

        assertEquals(
            listOf(
                Triple(cardA.id, bank.id, day(2026, 10, 10)),
                Triple(null, rewardA.id, day(2026, 10, 10)),
                Triple(cardB.id, bank.id, day(2026, 11, 2)),
                Triple(null, rewardB.id, day(2026, 11, 2)),
            ),
            affected.map { Triple(it.cardId, it.accountId, it.date) },
        )
    }

    @Test
    fun theCashRewardOfAnEditMovesToTheNewDateOfTheRecord() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        val record = world.cardExpense(card, 1_000, day(2026, 10, 10))
        world.reconcile(rewardAccount, november)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 2))

        assertEquals(listOf("回饋帳戶：2026/11"), lines(save(m)))
    }

    @Test
    fun aPostedCashRewardStaysOnItsFirstAccountAfterTheRewardAccountOfTheCardChanged() {
        val rewardA = world.cash("回饋甲", 0)
        val rewardB = world.cash("回饋乙", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardA)
        val record = world.cardExpense(card, 1_000, day(2026, 10, 10))
        world.cards.update(card.id, CardDraft("卡A", bank.id, rewardRate = RewardRate.parse("2"), rewardAccountId = rewardB.id))
        world.reconcile(rewardA, november)
        world.reconcile(rewardB, november)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 2))

        assertEquals(listOf("回饋甲：2026/11"), lines(save(m)))
    }

    @Test
    fun aPostedCashRewardStaysOnItsFirstAccountAfterTheCardLostItsRewardSettings() {
        val rewardA = world.cash("回饋甲", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardA)
        val record = world.cardExpense(card, 1_000, day(2026, 10, 10))
        world.cards.update(card.id, CardDraft("卡A", bank.id))
        world.reconcile(rewardA, november)
        val m = opened(record.id)
        m.setDate(day(2026, 11, 2))

        assertEquals(listOf("回饋甲：2026/11"), lines(save(m)))
    }

    @Test
    fun aPointsRewardLeavesNoCashRecordAfterTheSave() {
        val points = world.points("點數")
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = points)
        val added = world.transactions.recordsAffectedBySave(null, world.cardExpenseDraft(card, 1_000, day(2026, 10, 10)))
        val record = world.cardExpense(card, 1_000, day(2026, 10, 10))
        val edited = world.transactions.recordsAffectedBySave(record.id, world.draftOf(record).copy(amount = 2_000))

        assertEquals(1, added.size)
        assertEquals(2, edited.size)
        assertTrue(added.all { it.rewardForId == null })
        assertTrue(edited.all { it.rewardForId == null })
    }

    @Test
    fun theRecordsOfASaveOfADraftThatTheSaveRefusesAreNoneAndNothingIsThrown() {
        val record = world.expense(bank, 1, day(2026, 10, 1))
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        val noAccount = world.draftOf(record).copy(accountId = null)
        val noCreditedAmount = TransactionDraft(
            TransactionType.EXPENSE, day(2026, 10, 1), 100, bank.id, categoryId = world.food.id, cardId = card.id,
            consumptionCurrency = Currency.USD, rate = ExchangeRate.parse("31.5"), twdAmount = null,
        )
        val otherType = world.draftOf(record).copy(type = TransactionType.INCOME, categoryId = world.salary.id)

        assertFailsWith<DomainException> { world.transactions.add(noAccount) }
        assertFailsWith<DomainException> { world.transactions.add(noCreditedAmount) }
        assertFailsWith<DomainException> { world.transactions.edit(record.id, otherType) }
        assertEquals(emptyList(), world.transactions.recordsAffectedBySave(null, noAccount))
        assertEquals(emptyList(), world.transactions.recordsAffectedBySave(record.id, noAccount))
        assertEquals(emptyList(), world.transactions.recordsAffectedBySave(null, noCreditedAmount))
        assertEquals(emptyList(), world.transactions.recordsAffectedBySave(record.id, otherType))
    }

    @Test
    fun theRecordsOfASaveOfAMissingRecordAreNone() {
        assertEquals(emptyList(), world.transactions.recordsAffectedBySave("missing", world.draftOf(world.expense(bank, 1, day(2026, 10, 1)))))
    }

    @Test
    fun theRecordsOfADeleteAreTheRecordAndItsCashReward() {
        val rewardAccount = world.cash("回饋帳戶", 0)
        val card = world.card(bank, "卡A", closingDay = null, rewardRate = "2", rewardAccount = rewardAccount)
        val record = world.cardExpense(card, 1_000, day(2026, 10, 10))

        val affected = world.transactions.recordsAffectedByDelete(record.id)

        assertEquals(setOf(record.id), affected.filter { it.rewardForId == null }.map { it.id }.toSet())
        assertEquals(listOf(rewardAccount.id), affected.filter { it.rewardForId == record.id }.map { it.accountId })
        assertEquals(emptyList(), world.transactions.recordsAffectedByDelete("missing"))
    }

    @Test
    fun aRecordAffectedBySaveChangesNothingInTheStore() {
        val record = world.expense(bank, 500, day(2026, 10, 10))
        val before = world.transactionRepo.getAll()

        world.transactions.recordsAffectedBySave(record.id, world.draftOf(record).copy(amount = 900))
        world.transactions.recordsAffectedBySave(null, world.draftOf(record).copy(amount = 900))
        world.transactions.recordsAffectedByDelete(record.id)

        assertEquals(before, world.transactionRepo.getAll())
    }

    // ---- 信用卡-繳款.md 繳款 情境 ----

    private val payCard by lazy { world.card(bank, "卡A") }

    private fun payAdd(date: CalendarDate, amount: String = "500"): PaymentFormModel {
        val m = openedPay(PaymentFormEntry.Add(payCard.id))
        m.setDate(date)
        m.setAmount(amount)
        return m
    }

    @Test
    fun aPaymentAddInAReconciledMonthListsTheCardAndTheDeductAccountByName() {
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val m = payAdd(day(2026, 10, 20))

        val outcome = paySave(m)

        assertEquals(listOf("卡A：2026/10", "活存：2026/10"), payLines(outcome))
        assertTrue(world.paymentRepo.getAll().isEmpty())
    }

    @Test
    fun aPaymentListsOnlyTheCardWhenOnlyTheCardIsReconciled() {
        world.reconcile(payCard, october)
        val m = payAdd(day(2026, 10, 20))

        assertEquals(listOf("卡A：2026/10"), payLines(paySave(m)))
    }

    @Test
    fun aPaymentListsOnlyTheDeductAccountWhenOnlyTheAccountIsReconciled() {
        world.reconcile(bank, october)
        val m = payAdd(day(2026, 10, 20))

        assertEquals(listOf("活存：2026/10"), payLines(paySave(m)))
    }

    @Test
    fun aPaymentListsTheDeductAccountThatTheUserChoseAndNotTheBoundAccount() {
        world.reconcile(bank, october)
        world.reconcile(cash, october)
        val m = payAdd(day(2026, 10, 20))
        m.selectAccount(cash.id)

        assertEquals(listOf("現金：2026/10"), payLines(paySave(m)))
    }

    @Test
    fun aPaymentOfACardWithAClosingDayUsesTheCalendarMonthOfTheDateAndNotThePeriodOfTheClosingDay() {
        val closing = world.card(bank, "結帳卡", closingDay = 5)
        world.reconcile(closing, november)
        val inNovember = openedPay(PaymentFormEntry.Add(closing.id))
        inNovember.setDate(day(2026, 11, 2))
        inNovember.setAmount("500")

        assertEquals(listOf("結帳卡：2026/11"), payLines(paySave(inNovember)))
    }

    @Test
    fun aPaymentAfterTheClosingDayOfOctoberIsNotInTheReconciledNovemberOfThePeriod() {
        val closing = world.card(bank, "結帳卡", closingDay = 5)
        world.reconcile(closing, november)
        val inOctober = openedPay(PaymentFormEntry.Add(closing.id))
        inOctober.setDate(day(2026, 10, 20))
        inOctober.setAmount("500")

        val outcome = paySave(inOctober)

        assertEquals(PaymentSaveOutcome.Saved("新增成功，繳款已儲存。", PaymentFormOrigin.CardPage), outcome)
    }

    @Test
    fun aPaymentInAMonthThatIsNotReconciledSavesAtOnce() {
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val m = payAdd(day(2026, 11, 3))

        assertEquals(PaymentSaveOutcome.Saved("新增成功，繳款已儲存。", PaymentFormOrigin.CardPage), paySave(m))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun anEditOfAPaymentChecksTheMonthBeforeAndAfter() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        m.setDate(day(2026, 11, 10))

        assertEquals(listOf("卡A：2026/10", "活存：2026/10"), payLines(paySave(m)))
    }

    @Test
    fun anEditThatMovesAPaymentIntoAReconciledMonthListsTheMonthAfter() {
        val payment = world.pay(payCard, 500, day(2026, 11, 3), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        m.setDate(day(2026, 10, 20))

        assertEquals(listOf("卡A：2026/10"), payLines(paySave(m)))
    }

    @Test
    fun anEditBetweenTwoReconciledMonthsListsBothMonthsOfTheCard() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        world.reconcile(payCard, november)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        m.setDate(day(2026, 11, 3))

        assertEquals(listOf("卡A：2026/10", "卡A：2026/11"), payLines(paySave(m)))
    }

    @Test
    fun anEditThatChangesTheDeductAccountListsTheReconciledAccountsBeforeAndAfter() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(bank, october)
        world.reconcile(cash, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        m.selectAccount(cash.id)

        assertEquals(listOf("活存：2026/10", "現金：2026/10"), payLines(paySave(m)))
    }

    @Test
    fun aPaymentThatAlsoBreaksAMinimumBalanceShowsTheMinimumBalanceDialogFirst() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val lowCard = world.card(low, "低卡")
        world.reconcile(lowCard, october)
        val m = openedPay(PaymentFormEntry.Add(lowCard.id))
        m.setDate(day(2026, 10, 20))
        m.setAmount("2600")

        val first = paySave(m)

        assertEquals(listOf("低餘額：儲存後餘額 NT$ 400，存款下限 NT$ 1,000"), assertIs<PaymentSaveOutcome.ConfirmMinimum>(first).lines.map { it.text })
        assertNotNull(m.view().minimumDialog)
        assertNull(m.view().reconciledDialog)
    }

    @Test
    fun theReminderOfAPaymentShowsAfterTheMinimumBalanceDialogIsConfirmed() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val lowCard = world.card(low, "低卡")
        world.reconcile(lowCard, october)
        val m = openedPay(PaymentFormEntry.Add(lowCard.id))
        m.setDate(day(2026, 10, 20))
        m.setAmount("2600")
        paySave(m)

        val second = paySaveAnywayMinimum(m)

        assertEquals(listOf("低卡：2026/10"), payLines(second))
        assertNull(m.view().minimumDialog)
        assertNotNull(m.view().reconciledDialog)
        assertTrue(world.paymentRepo.getAll().isEmpty())
    }

    @Test
    fun backOnTheMinimumBalanceDialogOfAPaymentSaveInAReconciledMonthShowsNoReminderAndKeepsTheInput() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val lowCard = world.card(low, "低卡")
        world.reconcile(lowCard, october)
        world.reconcile(low, october)
        val m = openedPay(PaymentFormEntry.Add(lowCard.id))
        m.setDate(day(2026, 10, 20))
        m.setAmount("2600")
        assertIs<PaymentSaveOutcome.ConfirmMinimum>(paySave(m))
        val formBefore = m.state.form

        m.tapMinimumBack()

        assertNull(m.view().minimumDialog)
        assertNull(m.view().reconciledDialog)
        assertEquals("2600", m.view().form.amountText)
        assertEquals(formBefore, m.state.form)
        assertFalse(m.state.saving)
        assertTrue(m.view().canSave)
        assertTrue(world.paymentRepo.getAll().isEmpty())
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(lowCard))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(low))
    }

    @Test
    fun theSaveAfterTheReminderThatFollowedTheMinimumBalanceDialogOfAPaymentSavesThePayment() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val lowCard = world.card(low, "低卡")
        world.reconcile(lowCard, october)
        val m = openedPay(PaymentFormEntry.Add(lowCard.id))
        m.setDate(day(2026, 10, 20))
        m.setAmount("2600")
        paySave(m)
        paySaveAnywayMinimum(m)

        val third = paySaveAnywayReconciled(m)

        assertEquals(PaymentSaveOutcome.Saved("新增成功，繳款已儲存。", PaymentFormOrigin.CardPage), third)
        assertEquals(1, world.paymentRepo.getAll().size)
    }

    @Test
    fun theMinimumBalanceDialogOfAPaymentCanShowAfterTheReminderWasConfirmed() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 4_000, minimumBalance = 1_000)
        val lowCard = world.card(low, "低卡")
        world.reconcile(lowCard, october)
        val m = openedPay(PaymentFormEntry.Add(lowCard.id))
        m.setDate(day(2026, 10, 20))
        m.setAmount("2600")
        paySave(m)
        // Another write on the same device lowers the balance before the tap: the payment now goes below the minimum.
        world.expense(low, 500, day(2026, 10, 25))

        val second = paySaveAnywayReconciled(m)

        assertEquals(listOf("低餘額：儲存後餘額 NT$ 900，存款下限 NT$ 1,000"), assertIs<PaymentSaveOutcome.ConfirmMinimum>(second).lines.map { it.text })
    }

    @Test
    fun theMinimumBalanceDialogOfAPaymentThatShowsAfterTheReminderWasConfirmedKeepsTheConfirmationOfTheReminder() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 4_000, minimumBalance = 1_000)
        val lowCard = world.card(low, "低卡")
        world.reconcile(lowCard, october)
        val m = openedPay(PaymentFormEntry.Add(lowCard.id))
        m.setDate(day(2026, 10, 20))
        m.setAmount("2600")
        paySave(m)
        world.expense(low, 500, day(2026, 10, 25))
        paySaveAnywayReconciled(m)

        val third = paySaveAnywayMinimum(m)

        assertEquals(PaymentSaveOutcome.Saved("新增成功，繳款已儲存。", PaymentFormOrigin.CardPage), third)
        assertNull(m.view().reconciledDialog)
        assertEquals(1, world.paymentRepo.getAll().size)
    }

    @Test
    fun aNewPaymentSaveDoesNotKeepTheConfirmationOfTheReminderOfTheEarlierSave() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 4_000, minimumBalance = 1_000)
        val lowCard = world.card(low, "低卡")
        world.reconcile(lowCard, october)
        val m = openedPay(PaymentFormEntry.Add(lowCard.id))
        m.setDate(day(2026, 10, 20))
        m.setAmount("2600")
        paySave(m)
        world.expense(low, 500, day(2026, 10, 25))
        paySaveAnywayReconciled(m)
        // The user goes back to the form and starts a new save: the reminder asks again after the minimum balance dialog.
        m.tapMinimumBack()
        paySave(m)

        assertEquals(listOf("低卡：2026/10"), payLines(paySaveAnywayMinimum(m)))
    }

    @Test
    fun aNewPaymentSaveAfterBackDoesNotKeepTheMinimumConfirmationOfTheEarlierSave() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val lowCard = world.card(low, "低卡")
        world.reconcile(lowCard, october)
        val m = openedPay(PaymentFormEntry.Add(lowCard.id))
        m.setDate(day(2026, 10, 20))
        m.setAmount("2600")
        paySave(m)
        paySaveAnywayMinimum(m)
        m.tapReconciledBack()
        m.setAmount("600")
        paySave(m)

        val request = assertNotNull(m.tapReconciledSaveAnyway())

        assertFalse(request.minimumConfirmed)
    }

    @Test
    fun theReminderOfAPaymentSaveHasNoDeleteAnyway() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        m.setAmount("600")
        paySave(m)

        assertNull(m.tapReconciledDeleteAnyway())
        assertNotNull(m.view().reconciledDialog)
    }

    @Test
    fun theReminderAfterTheMinimumBalanceDialogOfAPaymentKeepsItsConfirmation() {
        val low = world.accounts.create("低餘額", AccountType.CURRENT, 3_000, minimumBalance = 1_000)
        val lowCard = world.card(low, "低卡")
        world.reconcile(lowCard, october)
        val m = openedPay(PaymentFormEntry.Add(lowCard.id))
        m.setDate(day(2026, 10, 20))
        m.setAmount("2600")
        paySave(m)
        paySaveAnywayMinimum(m)

        val request = assertNotNull(m.tapReconciledSaveAnyway())

        assertTrue(request.minimumConfirmed)
        assertTrue(request.reconciledConfirmed)
    }

    @Test
    fun aPaymentThatIsGoneIsReportedBeforeTheReminderOfASave() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        m.setAmount("600")
        world.paymentRepo.delete(payment.id)

        assertEquals(PaymentSaveOutcome.GoBack("儲存失敗，此繳款已不存在。", PaymentFormOrigin.CardPage), paySave(m))
        assertNull(m.view().reconciledDialog)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(payCard))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun anArchivedCardOfAnAddIsReportedBeforeTheReminder() {
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val m = payAdd(day(2026, 10, 20))
        world.archive(payCard)

        assertEquals(PaymentSaveOutcome.GoBack("儲存失敗，此信用卡(卡A)已封存，無法繳款。", PaymentFormOrigin.CardPage), paySave(m))
        assertNull(m.view().reconciledDialog)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(payCard))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
        assertTrue(world.paymentRepo.getAll().isEmpty())
    }

    @Test
    fun aDeductAccountArchivedSinceTheChoiceIsReportedBeforeTheReminder() {
        world.reconcile(payCard, october)
        world.reconcile(cash, october)
        val m = payAdd(day(2026, 10, 20))
        m.selectAccount(cash.id)
        world.archive(cash)

        assertEquals(PaymentSaveOutcome.Stay("儲存失敗，帳戶(現金)已封存，請重新選擇。", setOf(PaymentField.Account)), paySave(m))
        assertNull(m.view().reconciledDialog)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(payCard))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(cash))
        assertTrue(world.paymentRepo.getAll().isEmpty())
    }

    @Test
    fun backOnTheReminderOfAPaymentSaveClosesItKeepsTheFormAndSavesNothing() {
        world.reconcile(payCard, october)
        val m = payAdd(day(2026, 10, 20))
        paySave(m)
        val formBefore = m.state.form

        m.tapReconciledBack()

        assertNull(m.view().reconciledDialog)
        assertEquals(formBefore, m.state.form)
        assertFalse(m.state.saving)
        assertTrue(world.paymentRepo.getAll().isEmpty())
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(payCard))
    }

    @Test
    fun saveAnywayOnTheReminderOfAPaymentClosesItAndCoversTheFormWithTheSavingMask() {
        world.reconcile(payCard, october)
        val m = payAdd(day(2026, 10, 20))
        paySave(m)

        assertNotNull(m.tapReconciledSaveAnyway())

        assertNull(m.view().reconciledDialog)
        assertTrue(m.state.saving)
        assertNull(m.state.message)
    }

    @Test
    fun saveAnywayOnTheReminderOfAPaymentSavesAndBothObjectsBecomeNotReconciled() {
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val before = world.rowOf(payCard, october)
        val m = payAdd(day(2026, 10, 20))
        paySave(m)

        val outcome = paySaveAnywayReconciled(m)

        assertEquals(PaymentSaveOutcome.Saved("新增成功，繳款已儲存。", PaymentFormOrigin.CardPage), outcome)
        assertEquals(1, world.paymentRepo.getAll().size)
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(payCard))
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(bank))
        assertEquals(before.actualAmount, world.rowOf(payCard, october).actualAmount)
    }

    @Test
    fun saveAnywayOnTheReminderOfAPaymentEditSavesTheEdit() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id), withService = true)
        m.setAmount("700")
        paySave(m)

        val outcome = paySaveAnywayReconciled(m)

        assertEquals(PaymentSaveOutcome.Saved("儲存成功，繳款已更新。", PaymentFormOrigin.CardPage), outcome)
        assertEquals(700, storedPayment(payment)?.amount)
    }

    @Test
    fun aFailedWriteAfterSaveAnywayOfAPaymentKeepsTheStatusAndTheForm() {
        world.reconcile(payCard, october)
        val m = payAdd(day(2026, 10, 20))
        paySave(m)
        world.entryRepo.failOnSave = true

        val outcome = paySaveAnywayReconciled(m)

        assertEquals(PaymentSaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
        assertTrue(world.paymentRepo.getAll().isEmpty())
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(payCard))
        assertEquals("500", m.state.form.amountText)
    }

    @Test
    fun saveAnywayOfAPaymentStartsOneSaveOnlyAndTheSecondTapStartsNothing() {
        world.reconcile(payCard, october)
        val m = payAdd(day(2026, 10, 20))
        paySave(m)

        val first = assertNotNull(m.tapReconciledSaveAnyway())

        assertNull(m.tapReconciledSaveAnyway(), "a second tap while the save runs starts nothing")
        assertTrue(m.state.saving)
        assertEquals(PaymentSaveOutcome.Saved("新增成功，繳款已儲存。", PaymentFormOrigin.CardPage), m.finishSave(m.performSave(first)))
        assertEquals(1, world.paymentRepo.getAll().size, "the save wrote one payment")
        assertNull(m.tapReconciledSaveAnyway(), "a tap after the save ended starts nothing")
        assertEquals(1, world.paymentRepo.getAll().size, "and still one payment")
    }

    @Test
    fun aFailedStatusWriteAfterSaveAnywayOfAPaymentEndsTheMaskDrawsTheMessageAndShowsNoReminder() {
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val cardRowBefore = world.rowOf(payCard, october)
        val bankRowBefore = world.rowOf(bank, october)
        val m = payAdd(day(2026, 10, 20))
        paySave(m)
        val accountBefore = m.state.form.accountId
        world.entryRepo.failOnSave = true

        paySaveAnywayReconciled(m)

        val view = m.view()
        assertFalse(view.saving, "the mask is gone")
        val message = assertNotNull(view.message)
        assertEquals("儲存失敗，請重新操作。", message.text)
        assertTrue(message.isError)
        assertNull(view.reconciledDialog)
        assertEquals("500", view.form.amountText, "the form keeps its input")
        assertEquals(accountBefore, view.form.accountId)
        assertNull(m.tapReconciledSaveAnyway(), "no reminder is open to confirm again")
        assertTrue(world.paymentRepo.getAll().isEmpty())
        assertEquals(cardRowBefore, world.rowOf(payCard, october), "nothing more is written")
        assertEquals(bankRowBefore, world.rowOf(bank, october), "nothing more is written")
    }

    @Test
    fun aRetryAfterAFailedWriteOfAPaymentAsksForTheReminderAgainAndThenSaves() {
        world.reconcile(payCard, october)
        val m = payAdd(day(2026, 10, 20))
        paySave(m)
        world.entryRepo.failOnSave = true
        paySaveAnywayReconciled(m)
        world.entryRepo.failOnSave = false

        assertEquals(listOf("卡A：2026/10"), payLines(paySave(m)))
        assertEquals(PaymentSaveOutcome.Saved("新增成功，繳款已儲存。", PaymentFormOrigin.CardPage), paySaveAnywayReconciled(m))
        assertEquals(1, world.paymentRepo.getAll().size)
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(payCard))
    }

    @Test
    fun theSaveAfterBackOfAPaymentAsksForTheReminderAgain() {
        world.reconcile(payCard, october)
        val m = payAdd(day(2026, 10, 20))
        paySave(m)
        m.tapReconciledBack()

        assertEquals(listOf("卡A：2026/10"), payLines(paySave(m)))
    }

    private fun openedPayWithTheReminderOfAnEdit(): PaymentFormModel {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        m.setAmount("600")
        paySave(m)
        return m
    }

    @Test
    fun whileTheReminderOfAPaymentIsOpenTheFormTakesNoEdit() {
        val m = openedPayWithTheReminderOfAnEdit()

        m.setAmount("999")

        assertEquals("600", m.state.form.plainAmount)
    }

    @Test
    fun whileTheReminderOfAPaymentIsOpenTheFormTakesNoCancel() {
        val m = openedPayWithTheReminderOfAnEdit()

        val result = m.tapCancel()

        assertEquals(FormCancelResult.Ignored, result)
    }

    @Test
    fun whileTheReminderOfAPaymentIsOpenTheFormTakesNoSave() {
        val m = openedPayWithTheReminderOfAnEdit()

        val request = m.beginSave()

        assertNull(request)
    }

    @Test
    fun whileTheReminderOfAPaymentIsOpenTheFormTakesNoDelete() {
        val m = openedPayWithTheReminderOfAnEdit()

        val started = m.tapDelete()

        assertFalse(started)
    }

    @Test
    fun whileTheReminderOfAPaymentIsOpenTheMinimumBalanceDialogTakesNoConfirm() {
        val m = openedPayWithTheReminderOfAnEdit()

        val request = m.tapMinimumConfirm()

        assertNull(request)
    }

    @Test
    fun aPaymentFormWithoutTheReconciliationNeverShowsTheReminder() {
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Add(payCard.id), withService = false)
        m.setDate(day(2026, 10, 20))
        m.setAmount("500")

        assertEquals(PaymentSaveOutcome.Saved("新增成功，繳款已儲存。", PaymentFormOrigin.CardPage), paySave(m))
    }

    // ---- 信用卡-繳款.md 刪除 Dialog 情境 ----

    @Test
    fun aPaymentDeleteInAReconciledMonthShowsTheDeleteBodyAndKeepsTheDeleteDialog() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))

        val outcome = payDelete(m)

        assertEquals(listOf("卡A：2026/10", "活存：2026/10"), payDeleteLines(outcome))
        val reminder = assertNotNull(m.view().reconciledDialog)
        assertEquals("紀錄所在月份已對帳", reminder.title)
        assertEquals("刪除後，下列帳戶或信用卡在該月份將改為未對帳，是否仍要刪除？", reminder.body)
        assertEquals(listOf("卡A：2026/10", "活存：2026/10"), reminder.lines.map { it.text })
        assertEquals("返回", reminder.backLabel)
        assertEquals("仍要刪除", reminder.confirmLabel)
        assertNotNull(m.view().deleteDialog)
        assertNotNull(storedPayment(payment))
    }

    @Test
    fun afterBackOnTheReminderOfAPaymentDeleteTheDeleteDialogShowsAgain() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        payDelete(m)

        m.tapReconciledBack()

        assertNull(m.view().reconciledDialog)
        val delete = assertNotNull(m.view().deleteDialog)
        assertEquals("是否確認刪除此筆繳款？刪除後無法復原，扣款帳戶的餘額與信用卡的未繳金額將重新計算。", delete.body)
        assertFalse(delete.deleting)
        assertNull(delete.error)
        assertNotNull(storedPayment(payment))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(payCard))
    }

    @Test
    fun theReminderOfAPaymentSaveShowsTheSaveBodyAndTheButtonSaveAnyway() {
        world.reconcile(payCard, october)
        val m = payAdd(day(2026, 10, 20))
        paySave(m)

        val dialog = assertNotNull(m.view().reconciledDialog)

        assertEquals("紀錄所在月份已對帳", dialog.title)
        assertEquals("儲存後，下列帳戶或信用卡在該月份將改為未對帳，是否仍要儲存？", dialog.body)
        assertEquals(listOf("卡A：2026/10"), dialog.lines.map { it.text })
        assertEquals("返回", dialog.backLabel)
        assertEquals("仍要儲存", dialog.confirmLabel)
    }

    @Test
    fun deleteAnywayOfAPaymentClosesTheReminderAndTheDeleteDialogShowsTheDeleteInProgress() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        payDelete(m)

        val id = m.tapReconciledDeleteAnyway()

        assertEquals(payment.id, id)
        assertNull(m.view().reconciledDialog)
        assertTrue(assertNotNull(m.view().deleteDialog).deleting)
    }

    @Test
    fun deleteAnywayOfAPaymentDeletesAndBothObjectsBecomeNotReconciled() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        payDelete(m)
        val id = assertNotNull(m.tapReconciledDeleteAnyway())

        val outcome = m.finishDelete(m.performDelete(id, reconciledConfirmed = true))

        assertEquals(PaymentDeleteOutcome.Deleted("刪除成功，繳款已被刪除。", PaymentFormOrigin.CardPage), outcome)
        assertNull(storedPayment(payment))
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(payCard))
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(bank))
    }

    @Test
    fun theDeleteAfterDeleteAnywayAsksNoSecondReminderForAPayment() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        payDelete(m)

        assertEquals(PaymentDeleteOutcome.Deleted("刪除成功，繳款已被刪除。", PaymentFormOrigin.CardPage), payDeleteAnyway(m))
    }

    @Test
    fun theConfirmOfThePaymentDeleteDialogAfterBackShowsTheReminderAgain() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        payDelete(m)
        m.tapReconciledBack()

        val outcome = m.finishDelete(m.performDelete(assertNotNull(m.beginDelete())))

        assertEquals(listOf("卡A：2026/10"), payDeleteLines(outcome))
    }

    @Test
    fun aPaymentDeleteInAMonthThatIsNotReconciledDeletesAtOnce() {
        val payment = world.pay(payCard, 500, day(2026, 11, 3), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))

        assertEquals(PaymentDeleteOutcome.Deleted("刪除成功，繳款已被刪除。", PaymentFormOrigin.CardPage), payDelete(m))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(payCard))
    }

    @Test
    fun aPaymentThatIsGoneIsReportedBeforeTheReminderOfADelete() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        world.reconcile(bank, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        world.paymentRepo.delete(payment.id)

        assertEquals(PaymentDeleteOutcome.GoBack("刪除失敗，此繳款已不存在。", PaymentFormOrigin.CardPage), payDelete(m))
        assertNull(m.view().reconciledDialog)
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(payCard))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(bank))
    }

    @Test
    fun aFailedWriteOfAPaymentDeleteKeepsTheDialogOpenThePaymentAndTheStatus() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        payDelete(m)
        world.entryRepo.failOnSave = true

        val outcome = payDeleteAnyway(m)

        assertEquals(PaymentDeleteOutcome.Failed("刪除失敗，請重新操作。"), outcome)
        val delete = assertNotNull(m.view().deleteDialog)
        assertEquals("刪除失敗，請重新操作。", delete.error)
        assertFalse(delete.deleting)
        assertNotNull(storedPayment(payment))
        assertEquals(ReconciliationStatus.RECONCILED, statusOf(payCard))
    }

    @Test
    fun aFailedWriteOfAPaymentDeleteEndsTheMaskKeepsTheDialogWithTheMessageAndShowsNoReminder() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val rowBefore = world.rowOf(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        payDelete(m)
        world.entryRepo.failOnSave = true

        payDeleteAnyway(m)

        val view = m.view()
        assertNull(view.reconciledDialog)
        val delete = assertNotNull(view.deleteDialog)
        assertFalse(delete.deleting, "the mask is gone")
        assertEquals("刪除失敗，請重新操作。", delete.error)
        assertNull(m.tapReconciledDeleteAnyway(), "no reminder is open to confirm again")
        assertNotNull(storedPayment(payment))
        assertEquals(rowBefore, world.rowOf(payCard, october), "nothing more is written")
    }

    @Test
    fun aRetryAfterAFailedDeleteOfAPaymentAsksForTheReminderAgainAndThenDeletes() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        payDelete(m)
        world.entryRepo.failOnSave = true
        payDeleteAnyway(m)
        world.entryRepo.failOnSave = false

        assertEquals(listOf("卡A：2026/10"), payDeleteLines(m.finishDelete(m.performDelete(assertNotNull(m.beginDelete())))))
        assertEquals(PaymentDeleteOutcome.Deleted("刪除成功，繳款已被刪除。", PaymentFormOrigin.CardPage), payDeleteAnyway(m))
        assertNull(storedPayment(payment))
        assertEquals(ReconciliationStatus.UNRECONCILED, statusOf(payCard))
    }

    @Test
    fun whileTheDeleteReminderOfAPaymentIsOpenTheDeleteDialogTakesNoCancelAndNoConfirm() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        payDelete(m)

        assertFalse(m.cancelDelete())
        assertNull(m.beginDelete())
        assertNull(m.tapReconciledSaveAnyway())
    }

    @Test
    fun deleteAnywayOfAPaymentStartsOneDeleteOnly() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id))
        payDelete(m)

        assertNotNull(m.tapReconciledDeleteAnyway())

        assertNull(m.tapReconciledDeleteAnyway())
    }

    @Test
    fun theButtonsOfThePaymentReminderDoNothingWhenItIsNotOpen() {
        val m = openedPay(PaymentFormEntry.Add(payCard.id))

        assertNull(m.tapReconciledSaveAnyway())
        assertNull(m.tapReconciledDeleteAnyway())
        m.tapReconciledBack()

        assertNull(m.view().reconciledDialog)
    }

    @Test
    fun aPaymentDeleteWithoutTheReconciliationNeverShowsTheReminder() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val m = openedPay(PaymentFormEntry.Edit(payment.id), withService = false)

        assertEquals(PaymentDeleteOutcome.Deleted("刪除成功，繳款已被刪除。", PaymentFormOrigin.CardPage), payDelete(m))
    }

    @Test
    fun aCardPaymentOfTheMonthListOpensTheReminderAndReturnsToTheMonthList() {
        val payment = world.pay(payCard, 500, day(2026, 10, 10), bank)
        world.reconcile(payCard, october)
        val origin = PaymentFormOrigin.MonthList(october)
        val m = PaymentFormModel(
            world.payments, world.cards, world.accounts, world.unpaid, world.balances, { world.today },
            PaymentFormEntry.Edit(payment.id), origin, world.reconciliation,
        )
        m.open()
        assertNull(m.finishEntryRead(m.readEntry()))
        m.finishOptionsRead(m.readOptions())
        payDelete(m)

        val outcome = payDeleteAnyway(m)

        assertEquals(PaymentDeleteOutcome.Deleted("刪除成功，繳款已被刪除。", origin), outcome)
    }

    private companion object {
        /** Fails the case (by name, in `assertOrder`) when a condition that the case claims does not hold for its input. */
        fun must(what: String, holds: Boolean) = assertTrue(holds, "the condition does not hold for this input: $what")

        const val DELETE_BODY_OF_A_PLAIN_RECORD = "是否確認刪除此筆紀錄？刪除後無法復原，相關帳戶餘額將重新計算。"
    }
}
