package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.recurring.RecurringFixture
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RecurringRuleRepository
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A rule store that can be told to fail reads or writes, to test the failure scenarios. */
private class FlakyRuleRepository(private val inner: RecurringRuleRepository) : RecurringRuleRepository {
    var failReads = false
    var failWrites = false

    /** Runs at the start of every list read, to observe the model while a read runs. */
    var onRead: (() -> Unit)? = null

    override fun get(id: String): RecurringRule? {
        if (failReads) throw IllegalStateException("read failed")
        return inner.get(id)
    }

    override fun getAll(): List<RecurringRule> {
        onRead?.invoke()
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }

    override fun save(rule: RecurringRule) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.save(rule)
    }

    override fun delete(id: String) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.delete(id)
    }

    override fun saveAll(transactions: List<Transaction>, rules: List<RecurringRule>) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.saveAll(transactions, rules)
    }
}

class RecurringListModelTest {
    private val fx = RecurringFixture()
    private val flaky = FlakyRuleRepository(fx.ruleRepo)
    private val service = RecurringService(flaky, fx.transactions, fx.accountRepo, fx.categoryRepo)
    private val memory = RecurringListMemory()
    private val model = RecurringListModel(service, fx.accounts, fx.categories, today = { fx.today }, memory = memory)

    private val jan5 = CalendarDate(2027, 1, 5)

    /** Enters the page and reads the rules, as the screen does. */
    private fun opened(): RecurringListState {
        model.open()
        return model.load()
    }

    private fun createRule(draft: RecurringRuleDraft): RecurringRule =
        fx.recurring.create(draft, fx.today).rule

    private fun failure(text: String) = ActionOutcome.Failure(text)
    private fun success(text: String) = ActionOutcome.Success(text)

    // 載入與清單內容

    @Test
    fun enteringThePageShowsLoadingBeforeTheRulesAreRead() {
        assertEquals(RecurringListState.Initial, model.state)
        model.open()

        assertTrue(model.state.loading)
        assertEquals(RecurringListState.Initial, model.state)
        assertTrue(model.state.rows.isEmpty())
        assertNull(model.state.emptyText)
        assertNull(model.state.message)
        assertTrue(model.needsLoad)
    }

    @Test
    fun rulesAreListedNewestFirst() {
        fx.today = CalendarDate(2027, 1, 1)
        val first = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        val second = createRule(fx.income(RecurringPeriod.MONTHLY, jan5))
        val third = createRule(fx.transfer(RecurringPeriod.WEEKLY, jan5))

        val rows = opened().rows

        assertEquals(listOf(third.id, second.id, first.id), rows.map { it.id })
    }

    @Test
    fun anExpenseRuleShowsTypeAmountAccountCategoryPeriodStartDateAndState() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.MONTHLY, jan5, amount = 12_000))

        val row = opened().rows.single()

        assertEquals("支出", row.typeText)
        assertEquals(TransactionType.EXPENSE, row.type)
        assertEquals("12,000", row.amountText)
        assertEquals("活存", row.accountText)
        assertEquals("餐飲", row.categoryText)
        assertEquals("每月", row.periodText)
        assertEquals("2027/01/05", row.startDateText)
        assertEquals("啟用中", row.stateText)
        assertEquals(listOf("-"), row.reasonLines)
    }

    @Test
    fun anIncomeRuleShowsIncomeAndItsCategory() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.income(RecurringPeriod.YEARLY, jan5, amount = 45_000))

        val row = opened().rows.single()

        assertEquals("收入", row.typeText)
        assertEquals("45,000", row.amountText)
        assertEquals("薪資", row.categoryText)
        assertEquals("每年", row.periodText)
    }

    @Test
    fun aTransferRuleShowsSourceArrowTargetAndADashForTheCategory() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.transfer(RecurringPeriod.WEEKLY, jan5, amount = 3_000))

        val row = opened().rows.single()

        assertEquals("轉帳", row.typeText)
        assertEquals("活存 → 現金", row.accountText)
        assertEquals("-", row.categoryText)
        assertEquals("每週", row.periodText)
    }

    @Test
    fun aDailyRuleShowsDaily() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.DAILY, jan5))

        assertEquals("每日", opened().rows.single().periodText)
    }

    @Test
    fun anActiveRuleOffersEditPauseAndDeleteAndAPausedRuleOffersEditResumeAndDelete() {
        fx.today = CalendarDate(2027, 1, 1)
        val paused = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        fx.recurring.pause(paused.id)
        val active = createRule(fx.income(RecurringPeriod.MONTHLY, jan5))

        val rows = opened().rows.associateBy { it.id }

        assertEquals(
            listOf(RecurringAction.EDIT, RecurringAction.PAUSE, RecurringAction.DELETE),
            rows.getValue(active.id).actions,
        )
        assertEquals(
            listOf(RecurringAction.EDIT, RecurringAction.RESUME, RecurringAction.DELETE),
            rows.getValue(paused.id).actions,
        )
        assertEquals("暫停中", rows.getValue(paused.id).stateText)
        assertEquals(listOf("編輯", "恢復", "刪除"), rows.getValue(paused.id).actions.map { it.label })
        assertEquals(listOf("編輯", "暫停", "刪除"), rows.getValue(active.id).actions.map { it.label })
    }

    @Test
    fun noRuleShowsTheEmptyText() {
        val state = opened()

        assertFalse(state.loading)
        assertTrue(state.rows.isEmpty())
        assertEquals("尚無週期紀錄", state.emptyText)
        assertNull(state.message)
    }

    @Test
    fun aRuleWithAnArchivedAccountShowsTheReasonWithTheAccountName() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.DAILY, jan5))
        fx.accounts.archive(fx.bank.id)

        val row = opened().rows.single()

        assertEquals(listOf("帳戶「活存」已封存，暫不產生紀錄"), row.reasonLines)
    }

    @Test
    fun aRuleWithADisabledCategoryShowsTheReasonWithTheCategoryName() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.DAILY, jan5))
        fx.categories.disable(fx.food.id)

        val row = opened().rows.single()

        assertEquals(listOf("分類「餐飲」已停用，暫不產生紀錄"), row.reasonLines)
    }

    @Test
    fun anArchivedAccountAndADisabledCategoryGiveTwoLinesAccountFirst() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.DAILY, jan5))
        fx.categories.disable(fx.food.id)
        fx.accounts.archive(fx.bank.id)

        val row = opened().rows.single()

        assertEquals(
            listOf("帳戶「活存」已封存，暫不產生紀錄", "分類「餐飲」已停用，暫不產生紀錄"),
            row.reasonLines,
        )
    }

    @Test
    fun aTransferRuleNamesTheArchivedAccountNotTheOtherOne() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.transfer(RecurringPeriod.WEEKLY, jan5))
        fx.accounts.archive(fx.cash.id)

        val row = opened().rows.single()

        assertEquals(listOf("帳戶「現金」已封存，暫不產生紀錄"), row.reasonLines)
    }

    @Test
    fun aTransferRuleWithBothAccountsArchivedGivesOneLineForEach() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.transfer(RecurringPeriod.WEEKLY, jan5))
        fx.accounts.archive(fx.cash.id)
        fx.accounts.archive(fx.bank.id)

        val row = opened().rows.single()

        assertEquals(
            listOf("帳戶「活存」已封存，暫不產生紀錄", "帳戶「現金」已封存，暫不產生紀錄"),
            row.reasonLines,
        )
    }

    @Test
    fun theReasonShowsTheCurrentNameOfTheCategory() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.DAILY, jan5))
        fx.categories.disable(fx.food.id)
        fx.categories.rename(fx.food.id, "外食")

        val row = opened().rows.single()

        assertEquals(listOf("分類「外食」已停用，暫不產生紀錄"), row.reasonLines)
    }

    @Test
    fun aPausedRuleWithAnArchivedAccountStillShowsTheReason() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.DAILY, jan5))
        fx.recurring.pause(rule.id)
        fx.accounts.archive(fx.bank.id)

        val row = opened().rows.single()

        assertEquals(listOf("帳戶「活存」已封存，暫不產生紀錄"), row.reasonLines)
    }

    @Test
    fun theReasonsAreRestoredToADashAfterTheAccountIsRestored() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.DAILY, jan5))
        fx.accounts.archive(fx.bank.id)
        fx.accounts.unarchive(fx.bank.id)

        assertEquals(listOf("-"), opened().rows.single().reasonLines)
    }

    @Test
    fun aFirstQueryFailureShowsNoRowsNoEmptyTextAndTheQueryFailureMessage() {
        flaky.failReads = true

        val state = opened()

        assertFalse(state.loading)
        assertTrue(state.rows.isEmpty())
        assertNull(state.emptyText)
        assertEquals(failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun aLaterQueryFailureKeepsTheContentThatWasShownBefore() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        val before = opened().rows
        model.beginAction()
        model.pause("recurring-1")
        flaky.failReads = true

        val state = model.load()

        assertEquals(before, state.rows)
        assertEquals(failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun aSecondEntryToThePageStartsFromLoadingAgainWithTheLatestRules() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        createRule(fx.income(RecurringPeriod.MONTHLY, jan5))

        model.open()
        assertTrue(model.state.loading)
        assertEquals(2, model.load().rows.size)
    }

    // 編輯

    @Test
    fun editOfAnExistingRuleOpensTheForm() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()

        val result = model.tapEdit(rule.id)

        assertEquals(RecurringEditResult.Open(rule.id), result)
    }

    @Test
    fun editOfADeletedRuleStaysOnTheListReloadsAndShowsTheMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        fx.recurring.delete(rule.id)

        val result = model.tapEdit(rule.id)

        assertEquals(RecurringEditResult.Rejected("編輯失敗，此週期紀錄規則已不存在。"), result)
        assertTrue(model.needsLoad)
        val state = model.load()
        assertTrue(state.rows.isEmpty())
        assertEquals("尚無週期紀錄", state.emptyText)
        assertEquals(failure("編輯失敗，此週期紀錄規則已不存在。"), state.message)
    }

    // 暫停

    @Test
    fun pauseShowsTheMaskUntilTheResultIsShown() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()

        assertTrue(model.beginAction())
        assertTrue(model.state.busy)
        model.pause(rule.id)
        assertTrue(model.state.busy)
        val state = model.load()

        assertFalse(state.busy)
    }

    @Test
    fun aSecondActionWhileOneRunsIsRefused() {
        opened()

        assertTrue(model.beginAction())
        assertFalse(model.beginAction())
    }

    @Test
    fun pausingAnActiveRulePausesItAndShowsTheSuccessMessageAfterTheReload() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.beginAction()

        model.pause(rule.id)
        val state = model.load()

        assertEquals(RecurringState.PAUSED, fx.recurring.get(rule.id)?.state)
        assertEquals("暫停中", state.rows.single().stateText)
        assertEquals(success("暫停成功，此週期紀錄規則已暫停。"), state.message)
    }

    @Test
    fun pausingADeletedRuleReloadsTheListAndShowsTheNotFoundMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        fx.recurring.delete(rule.id)
        model.beginAction()

        model.pause(rule.id)
        val state = model.load()

        assertTrue(state.rows.isEmpty())
        assertEquals(failure("暫停失敗，此週期紀錄規則已不存在。"), state.message)
        assertFalse(state.busy)
    }

    @Test
    fun pausingAnAlreadyPausedRuleReloadsTheListAndShowsTheAlreadyPausedMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        fx.recurring.pause(rule.id)
        model.beginAction()

        model.pause(rule.id)
        val state = model.load()

        assertEquals("暫停中", state.rows.single().stateText)
        assertEquals(failure("暫停失敗，此週期紀錄規則已暫停。"), state.message)
    }

    @Test
    fun aWriteFailureOnPauseKeepsTheStateShowsTheMessageAndDoesNotReload() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        val before = opened()
        flaky.failWrites = true
        model.beginAction()

        val state = model.pause(rule.id)

        assertFalse(model.needsLoad)
        assertFalse(state.busy)
        assertEquals(before.rows, state.rows)
        assertEquals(failure("暫停失敗，請重新操作。"), state.message)
        assertEquals(RecurringState.ACTIVE, fx.recurring.get(rule.id)?.state)
    }

    @Test
    fun pauseCanBeRetriedAfterAWriteFailure() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        flaky.failWrites = true
        model.beginAction()
        model.pause(rule.id)
        flaky.failWrites = false

        assertTrue(model.beginAction())
        model.pause(rule.id)
        val state = model.load()

        assertEquals(success("暫停成功，此週期紀錄規則已暫停。"), state.message)
    }

    // 恢復

    @Test
    fun resumingAPausedRuleActivatesItWithASuccessMessageThatHasNoRecordCount() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        fx.recurring.pause(rule.id)
        opened()
        model.beginAction()

        model.resume(rule.id)
        val state = model.load()

        assertEquals(RecurringState.ACTIVE, fx.recurring.get(rule.id)?.state)
        assertEquals("啟用中", state.rows.single().stateText)
        assertEquals(success("恢復成功，此週期紀錄規則已恢復。"), state.message)
    }

    @Test
    fun resumeGeneratesNoRecordAndTheDueDateOfTodayWaitsForTheNextCatchUp() {
        fx.today = CalendarDate(2027, 3, 6)
        val rule = createRule(fx.expense(RecurringPeriod.DAILY, CalendarDate(2027, 3, 6)))
        fx.recurring.pause(rule.id)
        fx.today = CalendarDate(2027, 3, 10)
        opened()
        val recordsBefore = fx.records().size
        model.beginAction()

        model.resume(rule.id)
        model.load()

        assertEquals(recordsBefore, fx.records().size)
        assertEquals(1, fx.records().size, "only the record of the start day that the save generated")
        fx.recurring.catchUp(fx.today)
        assertEquals(CalendarDate(2027, 3, 10), fx.recordDates().last())
        assertFalse(fx.recordDates().any { it in CalendarDate(2027, 3, 7)..CalendarDate(2027, 3, 9) })
    }

    @Test
    fun resumingADeletedRuleReloadsTheListAndShowsTheNotFoundMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        fx.recurring.pause(rule.id)
        opened()
        fx.recurring.delete(rule.id)
        model.beginAction()

        model.resume(rule.id)
        val state = model.load()

        assertTrue(state.rows.isEmpty())
        assertEquals(failure("恢復失敗，此週期紀錄規則已不存在。"), state.message)
    }

    @Test
    fun resumingAnAlreadyActiveRuleReloadsTheListAndShowsTheAlreadyActiveMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        fx.recurring.pause(rule.id)
        opened()
        fx.recurring.resume(rule.id, fx.today)
        model.beginAction()

        model.resume(rule.id)
        val state = model.load()

        assertEquals("啟用中", state.rows.single().stateText)
        assertEquals(failure("恢復失敗，此週期紀錄規則已是啟用中。"), state.message)
    }

    @Test
    fun aWriteFailureOnResumeKeepsTheStateShowsTheMessageAndDoesNotReload() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        fx.recurring.pause(rule.id)
        val before = opened()
        flaky.failWrites = true
        model.beginAction()

        val state = model.resume(rule.id)

        assertFalse(model.needsLoad)
        assertFalse(state.busy)
        assertEquals(before.rows, state.rows)
        assertEquals(failure("恢復失敗，請重新操作。"), state.message)
        assertEquals(RecurringState.PAUSED, fx.recurring.get(rule.id)?.state)
    }

    @Test
    fun theReloadAfterAnActionThatFailsToReadShowsTheQueryFailureAndEndsTheMask() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        val before = opened()
        model.beginAction()
        model.pause(rule.id)
        flaky.failReads = true

        val state = model.load()

        assertFalse(state.busy)
        assertEquals(before.rows, state.rows)
        assertEquals(failure("查詢失敗，請重新操作。"), state.message)
    }

    // 刪除

    @Test
    fun deleteOfAnExistingRuleOpensTheDialogWithTheTextOfTheSpecification() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()

        val state = model.tapDelete(rule.id)

        val dialog = assertNotNull(state.deleteDialog)
        assertEquals(rule.id, dialog.ruleId)
        assertEquals("刪除", dialog.title)
        assertEquals("是否確認刪除此週期紀錄規則？已產生的紀錄會保留。", dialog.body)
        assertFalse(dialog.saving)
        assertFalse(model.needsLoad)
    }

    @Test
    fun deleteOfADeletedRuleStaysOnTheListReloadsAndShowsTheNotFoundMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        fx.recurring.delete(rule.id)

        val tapped = model.tapDelete(rule.id)
        assertNull(tapped.deleteDialog)
        val state = model.load()

        assertTrue(state.rows.isEmpty())
        assertEquals(failure("刪除失敗，此週期紀錄規則已不存在。"), state.message)
    }

    @Test
    fun cancelClosesTheDialogAndKeepsTheRule() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)

        val state = model.cancelDelete()

        assertNull(state.deleteDialog)
        assertNotNull(fx.recurring.get(rule.id))
        assertEquals(1, state.rows.size)
    }

    @Test
    fun confirmShowsTheMaskOnTheDialogAndAllowsOnlyOneConfirm() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)

        assertTrue(model.beginDelete())
        assertTrue(assertNotNull(model.state.deleteDialog).saving)
        assertFalse(model.beginDelete())
        val afterCancel = model.cancelDelete()
        assertTrue(assertNotNull(afterCancel.deleteDialog).saving, "cancel does nothing while the delete runs")
    }

    @Test
    fun confirmDeletesTheRuleClosesTheDialogRemovesTheRowAndShowsTheSuccessMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val keep = createRule(fx.income(RecurringPeriod.MONTHLY, jan5))
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)
        model.beginDelete()

        val closed = model.confirmDelete()
        assertNull(closed.deleteDialog)
        val state = model.load()

        assertNull(fx.recurring.get(rule.id))
        assertEquals(listOf(keep.id), state.rows.map { it.id })
        assertEquals(success("刪除成功，此週期紀錄規則已被刪除。"), state.message)
        assertFalse(state.busy)
    }

    @Test
    fun deletingARuleKeepsTheRecordsThatItGenerated() {
        fx.today = CalendarDate(2027, 1, 5)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        assertEquals(1, fx.records().size)
        opened()
        model.tapDelete(rule.id)
        model.beginDelete()

        model.confirmDelete()
        model.load()

        assertEquals(1, fx.records().size)
        assertTrue(fx.records().single().recurring)
    }

    @Test
    fun confirmOfADeletedRuleClosesTheDialogReloadsAndShowsTheNotFoundMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)
        fx.recurring.delete(rule.id)
        model.beginDelete()

        val closed = model.confirmDelete()
        assertNull(closed.deleteDialog)
        val state = model.load()

        assertTrue(state.rows.isEmpty())
        assertEquals(failure("刪除失敗，此週期紀錄規則已不存在。"), state.message)
    }

    @Test
    fun aWriteFailureOnConfirmKeepsTheDialogOpenWithoutTheMaskAndShowsTheMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)
        flaky.failWrites = true
        model.beginDelete()

        val state = model.confirmDelete()

        val dialog = assertNotNull(state.deleteDialog)
        assertFalse(dialog.saving)
        assertEquals("刪除失敗，請重新操作。", dialog.error)
        assertNull(state.message)
        assertFalse(model.needsLoad)
        assertNotNull(fx.recurring.get(rule.id))
    }

    @Test
    fun theDialogShowsNoFailureTextBeforeTheDeleteHasFailed() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()

        val shown = model.tapDelete(rule.id)
        model.beginDelete()

        assertNull(assertNotNull(shown.deleteDialog).error)
        assertNull(assertNotNull(model.state.deleteDialog).error)
    }

    @Test
    fun theFailureTextOfTheDialogGoesWhenTheDeleteIsTriedAgain() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)
        flaky.failWrites = true
        model.beginDelete()
        model.confirmDelete()

        assertTrue(model.beginDelete())

        val dialog = assertNotNull(model.state.deleteDialog)
        assertTrue(dialog.saving)
        assertNull(dialog.error)
    }

    @Test
    fun theFailureTextOfTheDialogIsNotKeptWhenTheDialogIsClosedAndOpenedAgain() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)
        flaky.failWrites = true
        model.beginDelete()
        model.confirmDelete()
        model.cancelDelete()

        model.tapDelete(rule.id)

        assertNull(assertNotNull(model.state.deleteDialog).error)
    }

    @Test
    fun aDeleteFailureShowsNoPageMessageSoItShowsOnceInTheDialogOnly() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)
        flaky.failWrites = true
        model.beginDelete()

        val state = model.confirmDelete()

        assertNull(state.message)
        assertNull(model.state.message)
    }

    @Test
    fun confirmCanBeRetriedAfterAWriteFailure() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)
        flaky.failWrites = true
        model.beginDelete()
        model.confirmDelete()
        flaky.failWrites = false

        assertTrue(model.beginDelete())
        val closed = model.confirmDelete()
        val state = model.load()

        assertNull(closed.deleteDialog)
        assertNull(fx.recurring.get(rule.id))
        assertEquals(success("刪除成功，此週期紀錄規則已被刪除。"), state.message)
    }

    @Test
    fun aMessageIsNotKeptForTheNextAction() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.beginAction()
        model.pause(rule.id)
        assertNotNull(model.load().message)

        model.beginAction()
        model.resume(rule.id)
        val state = model.load()

        assertEquals(success("恢復成功，此週期紀錄規則已恢復。"), state.message)
    }

    @Test
    fun theAccountOfARuleKeepsItsNameOnTheListWhenOtherAccountsExist() {
        fx.today = CalendarDate(2027, 1, 1)
        val extra = fx.accounts.create("旅遊基金", AccountType.CASH, 0)
        createRule(fx.expense(RecurringPeriod.MONTHLY, jan5).copy(accountId = extra.id))

        assertEquals("旅遊基金", opened().rows.single().accountText)
    }

    @Test
    fun anActionThatFailsOutsideTheModelEndsTheMaskAndShowsTheActionFailure() {
        opened()
        model.beginAction()

        val state = model.abortAction("暫停")

        assertFalse(state.busy)
        assertEquals(failure("暫停失敗，請重新操作。"), state.message)
    }

    @Test
    fun aDeleteThatFailsOutsideTheModelKeepsTheDialogOpenWithoutTheMask() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)
        model.beginDelete()

        val state = model.abortDelete()

        assertFalse(assertNotNull(state.deleteDialog).saving)
        assertEquals("刪除失敗，請重新操作。", assertNotNull(state.deleteDialog).error)
        assertNull(state.message)
    }

    // 規格情境補測

    @Test
    fun theReasonShowsTheCurrentNameOfTheArchivedAccountAfterARename() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.DAILY, jan5))
        fx.accounts.update(fx.bank.id, "舊錢包", 10_000)
        fx.accounts.archive(fx.bank.id)

        val row = opened().rows.single()

        assertEquals("舊錢包", row.accountText)
        assertEquals(listOf("帳戶「舊錢包」已封存，暫不產生紀錄"), row.reasonLines)
    }

    @Test
    fun pausingOneRuleOfSeveralLeavesTheRowsOfTheOthersUnchanged() {
        fx.today = CalendarDate(2027, 1, 1)
        val r1 = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        createRule(fx.income(RecurringPeriod.YEARLY, jan5))
        createRule(fx.transfer(RecurringPeriod.WEEKLY, jan5))
        createRule(fx.expense(RecurringPeriod.DAILY, jan5, amount = 250))
        val before = opened().rows.associateBy { it.id }
        model.beginAction()

        model.pause(r1.id)
        val after = model.load().rows

        assertEquals(4, after.size)
        assertEquals("暫停中", after.single { it.id == r1.id }.stateText)
        after.filter { it.id != r1.id }.forEach { assertEquals(before.getValue(it.id), it) }
    }

    @Test
    fun theDeleteDialogHasTheCancelAndConfirmButtonTexts() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()

        val dialog = assertNotNull(model.tapDelete(rule.id).deleteDialog)

        assertEquals("取消", dialog.cancelLabel)
        assertEquals("確認", dialog.confirmLabel)
    }

    @Test
    fun pausingARemovedRuleWithAFailingWriteGivesTheNotFoundMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        fx.recurring.delete(rule.id)
        flaky.failWrites = true
        model.beginAction()

        model.pause(rule.id)
        assertTrue(model.needsLoad, "the missing rule is a state error, so the list reads again")
        val state = model.load()

        assertEquals(failure("暫停失敗，此週期紀錄規則已不存在。"), state.message)
        assertFalse(state.busy)
    }

    @Test
    fun pausingAnAlreadyPausedRuleWithAFailingWriteGivesTheAlreadyPausedMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        fx.recurring.pause(rule.id)
        flaky.failWrites = true
        model.beginAction()

        model.pause(rule.id)
        val state = model.load()

        assertEquals(failure("暫停失敗，此週期紀錄規則已暫停。"), state.message)
        assertEquals("暫停中", state.rows.single().stateText)
    }

    @Test
    fun resumingARemovedRuleWithAFailingWriteGivesTheNotFoundMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        fx.recurring.pause(rule.id)
        opened()
        fx.recurring.delete(rule.id)
        flaky.failWrites = true
        model.beginAction()

        model.resume(rule.id)
        val state = model.load()

        assertEquals(failure("恢復失敗，此週期紀錄規則已不存在。"), state.message)
        assertTrue(state.rows.isEmpty())
    }

    @Test
    fun resumingAnAlreadyActiveRuleWithAFailingWriteGivesTheAlreadyActiveMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        fx.recurring.pause(rule.id)
        opened()
        fx.recurring.resume(rule.id, fx.today)
        flaky.failWrites = true
        model.beginAction()

        model.resume(rule.id)
        val state = model.load()

        assertEquals(failure("恢復失敗，此週期紀錄規則已是啟用中。"), state.message)
        assertEquals("啟用中", state.rows.single().stateText)
    }

    @Test
    fun resumeCanBeRetriedAfterAWriteFailure() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        fx.recurring.pause(rule.id)
        opened()
        flaky.failWrites = true
        model.beginAction()
        assertEquals(failure("恢復失敗，請重新操作。"), model.resume(rule.id).message)
        flaky.failWrites = false

        assertTrue(model.beginAction())
        model.resume(rule.id)
        val state = model.load()

        assertEquals(success("恢復成功，此週期紀錄規則已恢復。"), state.message)
        assertEquals("啟用中", state.rows.single().stateText)
        assertEquals(RecurringState.ACTIVE, fx.recurring.get(rule.id)?.state)
    }

    @Test
    fun confirmOfARemovedRuleWithAFailingWriteClosesTheDialogAndGivesTheNotFoundMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(rule.id)
        fx.recurring.delete(rule.id)
        flaky.failWrites = true
        model.beginDelete()

        val closed = model.confirmDelete()
        val state = model.load()

        assertNull(closed.deleteDialog)
        assertNull(state.deleteDialog)
        assertEquals(failure("刪除失敗，此週期紀錄規則已不存在。"), state.message)
    }

    @Test
    fun theMaskIsOnWhileAResumeRunsAndGoesOffWithTheSuccessMessage() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        fx.recurring.pause(rule.id)
        opened()

        assertTrue(model.beginAction())
        assertTrue(model.state.busy)
        assertTrue(model.resume(rule.id).busy)
        val state = model.load()

        assertFalse(state.busy)
        assertEquals(success("恢復成功，此週期紀錄規則已恢復。"), state.message)
    }

    // 處理中不接受其他點擊

    /** Two rules, the page entered, and one action started: the mask is on until the read ends. */
    private fun withBusyMask(): List<RecurringRule> {
        fx.today = CalendarDate(2027, 1, 1)
        val first = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        val second = createRule(fx.income(RecurringPeriod.MONTHLY, jan5))
        fx.recurring.pause(second.id)
        opened()
        assertTrue(model.beginAction())
        return listOf(first, second)
    }

    @Test
    fun aTapOnDeleteWhileTheMaskIsOnOpensNoDialogAndShowsNoMessage() {
        val (first, _) = withBusyMask()
        val before = model.state

        val state = model.tapDelete(first.id)

        assertEquals(before, state)
        assertNull(state.deleteDialog)
        assertNull(state.message)
        assertTrue(state.busy)
        assertFalse(model.needsLoad)
    }

    @Test
    fun aTapOnEditWhileTheMaskIsOnIsIgnored() {
        val (first, _) = withBusyMask()
        val before = model.state

        val result = model.tapEdit(first.id)

        assertEquals(RecurringEditResult.Ignored, result)
        assertEquals(before, model.state)
        assertFalse(model.needsLoad)
    }

    @Test
    fun aTapOnEditOfARemovedRuleWhileTheMaskIsOnStartsNoReload() {
        val (first, _) = withBusyMask()
        fx.recurring.delete(first.id)

        val result = model.tapEdit(first.id)

        assertEquals(RecurringEditResult.Ignored, result)
        assertFalse(model.needsLoad)
        assertNull(model.state.message)
    }

    @Test
    fun aTapOnPauseOrResumeWhileTheMaskIsOnStartsNothing() {
        withBusyMask()

        assertFalse(model.beginAction())
        assertTrue(model.state.busy)
        assertNull(model.state.message)
    }

    @Test
    fun theTapsWorkAgainAfterTheReadThatEndsTheMask() {
        val (first, second) = withBusyMask()
        model.pause(first.id)
        model.load()

        assertEquals(RecurringEditResult.Open(second.id), model.tapEdit(second.id))
        assertNotNull(model.tapDelete(second.id).deleteDialog)
    }

    @Test
    fun aTapOnDeleteOrEditWhileTheListIsLoadingDoesNothing() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        model.open()

        val state = model.tapDelete(rule.id)

        assertNull(state.deleteDialog)
        assertTrue(state.loading)
        assertEquals(RecurringEditResult.Ignored, model.tapEdit(rule.id))
        assertFalse(model.beginAction())
    }

    @Test
    fun aTapBeforeThePageIsEnteredDoesNothing() {
        fx.today = CalendarDate(2027, 1, 1)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))

        assertNull(model.tapDelete(rule.id).deleteDialog)
        assertEquals(RecurringEditResult.Ignored, model.tapEdit(rule.id))
        assertFalse(model.beginAction())
    }

    @Test
    fun aTapWhileAReadAfterAnActionIsWaitingDoesNothing() {
        fx.today = CalendarDate(2027, 1, 1)
        val first = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        val second = createRule(fx.income(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.beginAction()
        model.pause(first.id)
        assertTrue(model.needsLoad)

        assertNull(model.tapDelete(second.id).deleteDialog)
        assertEquals(RecurringEditResult.Ignored, model.tapEdit(second.id))
        model.load()
        assertNotNull(model.tapDelete(second.id).deleteDialog)
    }

    @Test
    fun aTapWhileAReadAfterARejectedTapIsWaitingDoesNothing() {
        fx.today = CalendarDate(2027, 1, 1)
        val first = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        val second = createRule(fx.income(RecurringPeriod.MONTHLY, jan5))
        opened()
        fx.recurring.delete(first.id)
        assertEquals(
            RecurringEditResult.Rejected("編輯失敗，此週期紀錄規則已不存在。"),
            model.tapEdit(first.id),
        )
        assertTrue(model.needsLoad)
        assertFalse(model.state.busy)

        assertNull(model.tapDelete(second.id).deleteDialog)
        assertEquals(RecurringEditResult.Ignored, model.tapEdit(second.id))
        assertFalse(model.beginAction())
        model.load()
        assertNotNull(model.tapDelete(second.id).deleteDialog)
    }

    @Test
    fun aTapWhileTheReadAfterADeleteRunsDoesNothingAndTapsWorkAgainAfterIt() {
        fx.today = CalendarDate(2027, 1, 1)
        val first = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        val second = createRule(fx.income(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(first.id)
        model.beginDelete()
        model.confirmDelete()
        assertTrue(model.needsLoad)
        var acceptedDuringRead: Boolean? = null
        var actionStartedDuringRead: Boolean? = null
        var editDuringRead: RecurringEditResult? = null
        flaky.onRead = {
            acceptedDuringRead = model.acceptsTaps
            actionStartedDuringRead = model.beginAction()
            editDuringRead = model.tapEdit(second.id)
        }

        val state = model.load()

        assertEquals(false, acceptedDuringRead)
        assertEquals(false, actionStartedDuringRead)
        assertEquals(RecurringEditResult.Ignored, editDuringRead)
        assertFalse(state.busy)
        assertTrue(model.acceptsTaps)
        assertTrue(model.beginAction())
    }

    @Test
    fun aTapOnAnotherRuleWhileTheDeleteDialogIsOpenDoesNothing() {
        fx.today = CalendarDate(2027, 1, 1)
        val first = createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        val second = createRule(fx.income(RecurringPeriod.MONTHLY, jan5))
        opened()
        model.tapDelete(first.id)

        val state = model.tapDelete(second.id)

        assertEquals(first.id, assertNotNull(state.deleteDialog).ruleId)
        assertEquals(RecurringEditResult.Ignored, model.tapEdit(second.id))
        assertFalse(model.beginAction())
    }

    // 再次進入頁面時查詢失敗

    @Test
    fun aFailedQueryOnALaterEntryShowsTheRowsOfTheLastSuccessfulQuery() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        createRule(fx.income(RecurringPeriod.MONTHLY, jan5))
        val firstVisit = opened()
        val laterVisit = RecurringListModel(service, fx.accounts, fx.categories, { fx.today }, memory)
        laterVisit.open()
        assertTrue(laterVisit.state.loading)
        flaky.failReads = true

        val state = laterVisit.load()

        assertFalse(state.loading)
        assertEquals(2, state.rows.size)
        assertEquals(firstVisit.rows, state.rows)
        assertEquals(failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun aFailedQueryOnTheFirstEntryStaysBlank() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        val firstVisit = RecurringListModel(service, fx.accounts, fx.categories, { fx.today }, RecurringListMemory())
        firstVisit.open()
        flaky.failReads = true

        val state = firstVisit.load()

        assertTrue(state.rows.isEmpty())
        assertNull(state.emptyText)
        assertEquals(failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun theLaterEntryShowsTheNewestSuccessfulQueryWhenAFailureFollows() {
        fx.today = CalendarDate(2027, 1, 1)
        createRule(fx.expense(RecurringPeriod.MONTHLY, jan5))
        opened()
        createRule(fx.income(RecurringPeriod.MONTHLY, jan5))
        opened()
        val laterVisit = RecurringListModel(service, fx.accounts, fx.categories, { fx.today }, memory)
        laterVisit.open()
        flaky.failReads = true

        val state = laterVisit.load()

        assertEquals(2, state.rows.size)
    }
}
