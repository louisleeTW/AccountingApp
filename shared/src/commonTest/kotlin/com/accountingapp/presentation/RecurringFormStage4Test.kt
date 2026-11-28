package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.recurring.RecurringFixture
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * The stage-4 changes of the rule form (週期紀錄-新增編輯.md 欄位說明 and 情境): the cycle 每 N 天 with 間隔天數, the accounts
 * without points accounts, and the order of the categories.
 */
class RecurringFormStage4Test {
    private val fx = RecurringFixture()

    private val tomorrow get() = CalendarDate(fx.today.year, fx.today.month, fx.today.day + 1)

    private fun model(editId: String? = null) =
        RecurringFormModel(fx.recurring, fx.accounts, fx.categories, today = { fx.today }, editId = editId)

    private fun opened(editId: String? = null): RecurringFormModel {
        val m = model(editId)
        m.open()
        if (editId != null) assertNull(m.finishRuleRead(m.readRule()))
        m.finishOptionsRead(m.readOptions())
        return m
    }

    private fun RecurringFormModel.fillEveryNDays(days: String) {
        setAmount("300")
        selectAccount(fx.bank.id)
        selectCategory(fx.food.id)
        selectPeriod(RecurringPeriod.EVERY_N_DAYS)
        setIntervalDays(days)
        selectStartDate(tomorrow)
    }

    private fun RecurringFormModel.saveNow(): RecurringSaveOutcome {
        val request = assertNotNull(beginSave())
        return finishSave(performSave(request))
    }

    private fun labels(options: List<RecurringOption>) = options.map { it.label }

    private fun createRule(draft: RecurringRuleDraft): RecurringRule = fx.recurring.create(draft, fx.today).rule

    private fun everyNDaysDraft(days: Int) = fx.expense(RecurringPeriod.EVERY_N_DAYS, tomorrow).copy(intervalDays = days)

    // ---- 週期 ----

    @Test
    fun thePeriodOptionsAreDailyWeeklyMonthlyYearlyAndEveryNDaysInThatOrder() {
        val m = opened()

        assertEquals(listOf("每日", "每週", "每月", "每年", "每 N 天"), labels(m.periodOptions))
        assertEquals(
            listOf(
                RecurringPeriod.DAILY, RecurringPeriod.WEEKLY, RecurringPeriod.MONTHLY, RecurringPeriod.YEARLY,
                RecurringPeriod.EVERY_N_DAYS,
            ),
            m.periodOptions.map { RecurringPeriod.valueOf(it.id) },
        )
        assertEquals(m.periodOptions, m.view().periodOptions)
    }

    @Test
    fun theFormStartsWithNoPeriodAndNoInterval() {
        val m = opened()

        assertNull(m.state.form.period)
        assertEquals("", m.state.form.intervalText)
        assertFalse(m.view().showsInterval)
    }

    // ---- 間隔天數 shows for 每 N 天 only and is cleared when hidden ----

    @Test
    fun theIntervalFieldShowsForEveryNDaysOnlyWithItsLabelAndPlaceholder() {
        val m = opened()

        for (period in listOf(RecurringPeriod.DAILY, RecurringPeriod.WEEKLY, RecurringPeriod.MONTHLY, RecurringPeriod.YEARLY)) {
            m.selectPeriod(period)
            assertFalse(m.view().showsInterval, period.name)
        }
        m.selectPeriod(RecurringPeriod.EVERY_N_DAYS)

        val view = m.view()
        assertTrue(view.showsInterval)
        assertEquals("間隔天數 *", view.intervalLabel)
        assertEquals("請輸入間隔天數", view.intervalPlaceholder)
    }

    @Test
    fun changingTheCycleAwayFromEveryNDaysHidesAndClearsTheInterval() {
        val m = opened()
        m.selectPeriod(RecurringPeriod.EVERY_N_DAYS)
        m.setIntervalDays("30")

        m.selectPeriod(RecurringPeriod.MONTHLY)

        assertEquals("", m.state.form.intervalText)
        assertFalse(m.view().showsInterval)
        m.selectPeriod(RecurringPeriod.EVERY_N_DAYS)
        assertEquals("", m.state.form.intervalText)
    }

    @Test
    fun clearingTheIntervalWithTheCycleChangeDoesNotLeaveItsEmptyMessageDrawn() {
        val m = opened()
        m.selectPeriod(RecurringPeriod.EVERY_N_DAYS)
        m.setIntervalDays("30")
        m.selectPeriod(RecurringPeriod.WEEKLY)
        m.selectPeriod(RecurringPeriod.EVERY_N_DAYS)

        assertNull(m.shownError(RecurringField.IntervalDays))
        assertTrue(RecurringField.IntervalDays !in m.state.touched)
    }

    // ---- the messages of 間隔天數 ----

    @Test
    fun anEmptyIntervalHoldsTheRequiredMessageAndDrawsItOnlyAfterTheFieldWasEdited() {
        val m = opened()
        m.selectPeriod(RecurringPeriod.EVERY_N_DAYS)

        assertEquals("請輸入間隔天數。", m.check.messages[RecurringField.IntervalDays])
        assertTrue(RecurringField.IntervalDays in m.check.missing)
        assertNull(m.shownError(RecurringField.IntervalDays))

        m.setIntervalDays("5")
        m.setIntervalDays("")

        assertEquals("請輸入間隔天數。", m.shownError(RecurringField.IntervalDays))
        assertEquals("請輸入間隔天數。", m.view().errors[RecurringField.IntervalDays])
    }

    @Test
    fun anIntervalOf1And366And2Point5EachShowTheRangeMessage() {
        val m = opened()
        m.selectPeriod(RecurringPeriod.EVERY_N_DAYS)

        for (text in listOf("1", "366", "2.5")) {
            m.setIntervalDays(text)
            assertEquals("間隔天數須為 2 到 365 的整數。", m.shownError(RecurringField.IntervalDays), text)
            assertEquals("間隔天數須為 2 到 365 的整數。", m.view().errors[RecurringField.IntervalDays], text)
            assertTrue(RecurringField.IntervalDays !in m.check.missing, text)
        }
    }

    @Test
    fun anIntervalOf0AndNegativeAndWithAPlusSignAndTextAndADecimalPointAndATooLongNumberShowTheRangeMessage() {
        val m = opened()
        m.selectPeriod(RecurringPeriod.EVERY_N_DAYS)

        for (text in listOf("0", "-3", "+30", "abc", "30.0", "3e1", "99999999999999999999")) {
            m.setIntervalDays(text)
            assertEquals("間隔天數須為 2 到 365 的整數。", m.shownError(RecurringField.IntervalDays), text)
        }
    }

    @Test
    fun anIntervalOf2And30And365HasNoMessage() {
        val m = opened()
        m.selectPeriod(RecurringPeriod.EVERY_N_DAYS)

        for (text in listOf("2", "30", "365")) {
            m.setIntervalDays(text)
            assertNull(m.check.messages[RecurringField.IntervalDays], text)
            assertNull(m.shownError(RecurringField.IntervalDays), text)
        }
    }

    @Test
    fun theSaveButtonIsOffForAnEmptyOrInvalidIntervalAndOnForAValidOne() {
        val m = opened()
        m.fillEveryNDays("")

        assertFalse(m.canSave)
        m.setIntervalDays("1")
        assertFalse(m.canSave)
        m.setIntervalDays("366")
        assertFalse(m.canSave)
        m.setIntervalDays("2.5")
        assertFalse(m.canSave)
        m.setIntervalDays("30")
        assertTrue(m.canSave)
        assertTrue(m.view().canSave)
    }

    @Test
    fun theIntervalIsNotCheckedWhenTheCycleIsNotEveryNDays() {
        val m = opened()
        m.setAmount("300")
        m.selectAccount(fx.bank.id)
        m.selectCategory(fx.food.id)
        m.selectPeriod(RecurringPeriod.MONTHLY)
        m.selectStartDate(tomorrow)

        assertNull(m.check.messages[RecurringField.IntervalDays])
        assertTrue(m.canSave)
    }

    // ---- saving ----

    @Test
    fun savingACycleOfEvery30DaysCreatesTheRuleWithN30() {
        val m = opened()
        m.fillEveryNDays("30")

        val outcome = m.saveNow()

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則。"), outcome)
        val rule = fx.recurring.list().single()
        assertEquals(RecurringPeriod.EVERY_N_DAYS, rule.period)
        assertEquals(30, rule.intervalDays)
    }

    @Test
    fun aSaveOfAnInvalidIntervalWritesNothingAndStaysOnTheForm() {
        val m = opened()
        m.fillEveryNDays("30")
        val request = assertNotNull(m.beginSave())
        val invalid = request.copy(form = request.form.copy(intervalText = "1"))

        val outcome = m.performSave(invalid)

        assertEquals(RecurringSaveOutcome.Stay(RecurringFormModel.SAVE_FAILED_MESSAGE), outcome)
        assertTrue(fx.recurring.list().isEmpty())
    }

    @Test
    fun theCheckOfTheFormComesBeforeTheReadOfTheStoredRule() {
        val rule = createRule(everyNDaysDraft(30))
        val m = opened(rule.id)
        m.setIntervalDays("1")
        fx.recurring.delete(rule.id)
        val request = RecurringSaveRequest(m.state.form, rule.id)

        val outcome = m.performSave(request)

        assertEquals(RecurringSaveOutcome.Stay(RecurringFormModel.SAVE_FAILED_MESSAGE), outcome)
    }

    @Test
    fun aHiddenIntervalThatTheFormStillHoldsIsNotSaved() {
        val m = opened()
        m.fillEveryNDays("30")
        val request = assertNotNull(m.beginSave())
        val hidden = request.copy(form = request.form.copy(period = RecurringPeriod.MONTHLY, intervalText = "30"))

        val outcome = m.performSave(hidden)

        assertIs<RecurringSaveOutcome.Saved>(outcome)
        assertNull(fx.recurring.list().single().intervalDays)
    }

    // ---- editing ----

    @Test
    fun anEditOfARuleOfEvery30DaysOpensWithTheCycleAndTheIntervalFilled() {
        val rule = createRule(everyNDaysDraft(30))

        val m = opened(rule.id)

        assertEquals(RecurringPeriod.EVERY_N_DAYS, m.state.form.period)
        assertEquals("30", m.state.form.intervalText)
        assertTrue(m.view().showsInterval)
        assertTrue(m.canSave)
    }

    @Test
    fun aChangeOfTheIntervalOfAnEditMakesTheFormChangedAndTheSaveStoresTheNewN() {
        val rule = createRule(everyNDaysDraft(30))
        val m = opened(rule.id)
        assertEquals(FormCancelResult.Leave, m.tapCancel())

        m.setIntervalDays("10")

        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
        m.cancelDiscard()
        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        assertEquals(10, fx.recurring.get(rule.id)!!.intervalDays)
    }

    @Test
    fun anEditThatChangesTheCycleToMonthlyStoresNoInterval() {
        val rule = createRule(everyNDaysDraft(30))
        val m = opened(rule.id)

        m.selectPeriod(RecurringPeriod.MONTHLY)
        m.saveNow()

        val stored = fx.recurring.get(rule.id)!!
        assertEquals(RecurringPeriod.MONTHLY, stored.period)
        assertNull(stored.intervalDays)
    }

    @Test
    fun aRuleOfAnotherCycleOpensWithAnEmptyInterval() {
        val rule = createRule(fx.expense(RecurringPeriod.WEEKLY, tomorrow))

        val m = opened(rule.id)

        assertEquals("", m.state.form.intervalText)
        assertFalse(m.view().showsInterval)
    }

    // ---- accounts without points accounts ----

    @Test
    fun withOneCurrentAccountAndOnePointsAccountTheExpenseFormListsOnlyTheCurrentAccount() {
        fx.accounts.archive(fx.cash.id)
        fx.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩")

        val m = opened()

        assertEquals(listOf("活存"), labels(m.accountOptions))
        assertEquals(listOf("活存"), labels(m.view().accountOptions))
        assertNull(m.noAccountsHint)
        assertTrue(m.accountFieldEnabled)
    }

    @Test
    fun withOneCurrentAccountAndOnePointsAccountTheTransferFormShowsTheNoAccountHint() {
        fx.accounts.archive(fx.cash.id)
        fx.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩")
        val m = opened()

        m.setType(TransactionType.TRANSFER)

        assertEquals("尚無可用帳戶，請先新增帳戶。", m.noAccountsHint)
        assertEquals("尚無可用帳戶，請先新增帳戶。", m.view().noAccountsHint)
        assertFalse(m.accountFieldEnabled)
        assertFalse(m.canSave)
        assertEquals(FormLink.ToAddAccount, m.tapAddAccountLink())
    }

    @Test
    fun withOnlyPointsAccountsTheExpenseFormShowsTheNoAccountHintAndOffersNoAccount() {
        fx.accounts.archive(fx.bank.id)
        fx.accounts.archive(fx.cash.id)
        fx.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩")

        val m = opened()

        assertTrue(m.accountOptions.isEmpty())
        assertEquals("尚無可用帳戶，請先新增帳戶。", m.noAccountsHint)
        assertFalse(m.accountFieldEnabled)
        m.setAmount("300")
        m.selectCategory(fx.food.id)
        m.selectPeriod(RecurringPeriod.MONTHLY)
        m.selectStartDate(tomorrow)
        assertFalse(m.canSave)
    }

    @Test
    fun twoCurrentAccountsAndAPointsAccountGiveATransferWithoutTheHintAndNoPointsAccountInEitherList() {
        val points = fx.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩")
        val m = opened()
        m.setType(TransactionType.TRANSFER)

        assertNull(m.noAccountsHint)
        assertEquals(listOf("活存", "現金"), labels(m.accountOptions))
        m.selectAccount(fx.bank.id)
        assertEquals(listOf("現金"), labels(m.toAccountOptions))
        assertTrue(m.accountOptions.none { it.id == points.id } && m.toAccountOptions.none { it.id == points.id })
    }

    @Test
    fun aPointsAccountIsNotChosenByASelect() {
        val points = fx.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩")
        val m = opened()

        m.selectAccount(points.id)

        assertNull(m.state.form.accountId)
    }

    @Test
    fun anEditedRuleWithAnArchivedAccountKeepsThatAccountAndShowsNoHintWhenOnlyPointsAccountsAreLeft() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        fx.accounts.archive(fx.bank.id)
        fx.accounts.archive(fx.cash.id)
        fx.accounts.create("航空哩程", AccountType.POINTS, 0, pointsUnit = "哩")

        val m = opened(rule.id)

        assertEquals(listOf("活存（已封存）"), labels(m.accountOptions))
        assertNull(m.noAccountsHint)
    }

    // ---- the order of the categories ----

    @Test
    fun theExpenseCategoriesListTheFixedOnesFirstInTheOrderFeeAdjustmentAndThenTheOthersByCreationOrder() {
        fx.categories.ensureFixedCategories()
        fx.categories.add(CategoryType.EXPENSE, "娛樂")
        fx.categories.add(CategoryType.EXPENSE, "交通")

        val m = opened()

        assertEquals(listOf("手續費", "對帳調整", "餐飲", "娛樂", "交通"), labels(m.categoryOptions))
        assertEquals(m.categoryOptions, m.view().categoryOptions)
    }

    @Test
    fun theIncomeCategoriesListTheFixedOnesFirstInTheOrderRewardAdjustmentAndThenTheOthersByCreationOrder() {
        fx.categories.ensureFixedCategories()
        fx.categories.add(CategoryType.INCOME, "獎金")
        val m = opened()

        m.setType(TransactionType.INCOME)

        assertEquals(listOf("信用卡回饋", "對帳調整", "薪資", "獎金"), labels(m.categoryOptions))
    }

    @Test
    fun aDisabledCategoryOfTheEditedRuleKeepsItsPlaceInTheCreationOrderAndIsNotMovedToTheEnd() {
        fx.categories.ensureFixedCategories()
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        fx.categories.add(CategoryType.EXPENSE, "交通")
        fx.categories.disable(fx.food.id)

        val m = opened(rule.id)

        assertEquals(listOf("手續費", "對帳調整", "餐飲（已停用）", "交通"), labels(m.categoryOptions))
    }

    @Test
    fun aDisabledCategoryThatTheRuleDoesNotUseIsNotListed() {
        fx.categories.ensureFixedCategories()
        val other = fx.categories.add(CategoryType.EXPENSE, "交通")
        fx.categories.disable(other.id)

        val m = opened()

        assertEquals(listOf("手續費", "對帳調整", "餐飲"), labels(m.categoryOptions))
    }
}
