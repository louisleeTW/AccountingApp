package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.recurring.RecurringFixture
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleRepository
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.recurring.RecurringState
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A rule store that can be told to fail reads or writes, to test the failure scenarios. */
private class FlakyRules(private val inner: RecurringRuleRepository) : RecurringRuleRepository {
    var failReads = false
    var failWrites = false
    var cancelWrites = false

    override fun get(id: String): RecurringRule? {
        if (failReads) throw IllegalStateException("read failed")
        return inner.get(id)
    }

    override fun getAll(): List<RecurringRule> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }

    override fun save(rule: RecurringRule) {
        if (cancelWrites) throw CancellationException("cancelled")
        if (failWrites) throw IllegalStateException("write failed")
        inner.save(rule)
    }

    override fun delete(id: String) = inner.delete(id)

    override fun saveAll(transactions: List<Transaction>, rules: List<RecurringRule>) {
        if (cancelWrites) throw CancellationException("cancelled")
        if (failWrites) throw IllegalStateException("write failed")
        inner.saveAll(transactions, rules)
    }
}

/** An account store whose reads can be told to fail, for the failed read of the options. */
private class FlakyAccounts(private val inner: AccountRepository) : AccountRepository {
    var failReads = false

    override fun get(id: String): Account? = inner.get(id)
    override fun getAll(): List<Account> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }

    override fun save(account: Account) = inner.save(account)
}

class RecurringFormModelTest {
    private val fx = RecurringFixture()
    private val flakyRules = FlakyRules(fx.ruleRepo)
    private val flakyAccounts = FlakyAccounts(fx.accountRepo)
    private val rules = RecurringService(flakyRules, fx.transactions, fx.accountRepo, fx.categoryRepo)
    private val accountsForForm = AccountService(flakyAccounts, InMemoryPointsRecordRepository(), InMemoryCardRepository())

    private fun model(editId: String? = null) =
        RecurringFormModel(rules, accountsForForm, fx.categories, today = { fx.today }, editId = editId)

    /** Enters the form and reads what the screen reads: the rule (edit) and then the options. */
    private fun opened(editId: String? = null): RecurringFormModel {
        val m = model(editId)
        m.open()
        if (editId != null) assertNull(m.finishRuleRead(m.readRule()))
        m.finishOptionsRead(m.readOptions())
        return m
    }

    /** A form of an expense that can be saved, starting [start]. */
    private fun RecurringFormModel.fillExpense(
        start: CalendarDate = CalendarDate(2027, 3, 1),
        amount: String = "300",
        period: RecurringPeriod = RecurringPeriod.MONTHLY,
    ) {
        setAmount(amount)
        selectAccount(fx.bank.id)
        selectCategory(fx.food.id)
        selectPeriod(period)
        selectStartDate(start)
    }

    /** A form of a transfer from the bank to the cash account that can be saved, starting [start]. */
    private fun RecurringFormModel.fillTransfer(
        start: CalendarDate = CalendarDate(fx.today.year, fx.today.month, fx.today.day + 1),
        amount: String = "500",
        period: RecurringPeriod = RecurringPeriod.WEEKLY,
    ) {
        setType(TransactionType.TRANSFER)
        setAmount(amount)
        selectAccount(fx.bank.id)
        selectToAccount(fx.cash.id)
        selectPeriod(period)
        selectStartDate(start)
    }

    private fun RecurringFormModel.saveNow(): RecurringSaveOutcome {
        val request = assertNotNull(beginSave())
        return finishSave(performSave(request))
    }

    private fun createRule(
        draft: com.accountingapp.domain.recurring.RecurringRuleDraft,
    ): RecurringRule = fx.recurring.create(draft, fx.today).rule

    private val today get() = fx.today
    private val tomorrow get() = CalendarDate(today.year, today.month, today.day + 1)
    private val yesterday get() = CalendarDate(today.year, today.month, today.day - 1)

    private fun labels(options: List<RecurringOption>) = options.map { it.label }

    // 進入頁面

    @Test
    fun thePageTitleIsKnownBeforeTheModelExistsFromTheEditId() {
        assertEquals("新增週期紀錄", RecurringFormModel.titleFor(null))
        assertEquals("編輯週期紀錄", RecurringFormModel.titleFor("rule-1"))
    }

    @Test
    fun theAddFormStartsBlankWithTheTypeSetToExpense() {
        val m = model()
        m.open()

        assertEquals(RecurringForm(), m.state.form)
        assertEquals(TransactionType.EXPENSE, m.state.form.type)
        assertEquals("", m.state.form.amountText)
        assertNull(m.state.form.accountId)
        assertNull(m.state.form.categoryId)
        assertNull(m.state.form.period)
        assertNull(m.state.form.startDate)
        assertEquals("", m.state.form.note)
        assertEquals("新增週期紀錄", m.title)
        assertFalse(m.state.ruleLoading)
    }

    @Test
    fun theEditFormShowsLoadingUntilTheRuleIsRead() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow, amount = 1200, note = "房租"))
        val m = model(rule.id)
        m.open()

        assertTrue(m.state.ruleLoading)
        assertEquals("編輯週期紀錄", m.title)

        assertNull(m.finishRuleRead(m.readRule()))

        assertFalse(m.state.ruleLoading)
        assertEquals(
            RecurringForm(TransactionType.EXPENSE, "1200", fx.bank.id, null, fx.food.id, RecurringPeriod.MONTHLY, tomorrow, "房租"),
            m.state.form,
        )
    }

    @Test
    fun theEditFormOfATransferShowsBothAccounts() {
        val rule = createRule(fx.transfer(RecurringPeriod.WEEKLY, tomorrow))
        val m = opened(rule.id)

        assertEquals(TransactionType.TRANSFER, m.state.form.type)
        assertEquals(fx.bank.id, m.state.form.accountId)
        assertEquals(fx.cash.id, m.state.form.toAccountId)
        assertNull(m.state.form.categoryId)
    }

    @Test
    fun aRuleThatNoLongerExistsReturnsToTheListWithTheEditError() {
        val m = model("recurring-99")
        m.open()

        assertEquals("編輯失敗，此週期紀錄規則已不存在。", m.finishRuleRead(m.readRule()))
    }

    @Test
    fun aFailedReadOfTheRuleReturnsToTheListWithTheQueryError() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = model(rule.id)
        m.open()
        flakyRules.failReads = true

        assertEquals("查詢失敗，請重新操作。", m.finishRuleRead(m.readRule()))
    }

    @Test
    fun aCancelledReadOfTheRuleIsNotAFailure() {
        val cancelling = RecurringFormModel(
            RecurringService(object : RecurringRuleRepository by fx.ruleRepo {
                override fun get(id: String): RecurringRule? = throw CancellationException("left the screen")
            }, fx.transactions, fx.accountRepo, fx.categoryRepo),
            fx.accounts, fx.categories, { fx.today }, "recurring-1",
        )

        cancelling.open()

        assertFailsWith<CancellationException> { cancelling.readRule() }
    }

    // 選項讀取

    @Test
    fun whileTheOptionsLoadTheAccountAndCategoryFieldsAreOffAndSaveIsOff() {
        val m = model()
        m.open()
        m.fillExpense()

        assertEquals(LoadState.LOADING, m.state.options)
        assertTrue(m.optionsLoading)
        assertFalse(m.accountFieldEnabled)
        assertFalse(m.categoryFieldEnabled)
        assertFalse(m.canSave)
        assertNull(m.beginSave())
    }

    @Test
    fun afterTheOptionsLoadTheFieldsAreOnAndTheFilledFormCanBeSaved() {
        val m = opened()
        m.fillExpense()

        assertEquals(LoadState.READY, m.state.options)
        assertFalse(m.optionsLoading)
        assertTrue(m.accountFieldEnabled)
        assertTrue(m.categoryFieldEnabled)
        assertTrue(m.canSave)
    }

    @Test
    fun aFailedReadOfTheOptionsKeepsTheFormAndShowsTheErrorWithRetry() {
        val m = model()
        m.open()
        m.setAmount("300")
        flakyAccounts.failReads = true

        m.finishOptionsRead(m.readOptions())

        assertEquals(LoadState.FAILED, m.state.options)
        assertEquals("查詢失敗，請重新操作。", m.optionsError)
        assertEquals("重試", m.retryLabel)
        assertEquals("300", m.state.form.amountText)
        assertFalse(m.canSave)
        assertFalse(m.accountFieldEnabled)
    }

    @Test
    fun retryReadsTheOptionsAgainAndTheFormRecovers() {
        val m = model()
        m.open()
        flakyAccounts.failReads = true
        m.finishOptionsRead(m.readOptions())

        assertTrue(m.tapRetry())
        assertEquals(LoadState.LOADING, m.state.options)
        assertNull(m.optionsError)

        flakyAccounts.failReads = false
        m.finishOptionsRead(m.readOptions())

        assertEquals(LoadState.READY, m.state.options)
        assertEquals(setOf("現金", "活存"), labels(m.accountOptions).toSet())
        m.fillExpense()
        assertTrue(m.canSave)
    }

    @Test
    fun retryDoesNothingWhenTheOptionsDidNotFail() {
        val m = opened()

        assertFalse(m.tapRetry())
        assertEquals(LoadState.READY, m.state.options)
    }

    @Test
    fun aSecondFailureOfTheRetryShowsTheErrorAgain() {
        val m = model()
        m.open()
        flakyAccounts.failReads = true
        m.finishOptionsRead(m.readOptions())
        m.tapRetry()

        m.finishOptionsRead(m.readOptions())

        assertEquals(LoadState.FAILED, m.state.options)
        assertEquals("查詢失敗，請重新操作。", m.optionsError)
    }

    // 選項清單

    @Test
    fun accountOptionsAreTheActiveAccountsByNameAscending() {
        val archived = fx.accounts.create("舊錢包", AccountType.CASH, 0)
        fx.accounts.archive(archived.id)
        fx.accounts.create("保險", AccountType.CASH, 0) // created last, sorts first
        val m = opened()

        assertEquals(listOf("保險", "活存", "現金"), labels(m.accountOptions))
    }

    @Test
    fun categoryOptionsAreTheEnabledCategoriesOfTheTypeByCreationOrder() {
        val taxi = fx.categories.add(CategoryType.EXPENSE, "交通")
        val old = fx.categories.add(CategoryType.EXPENSE, "舊分類")
        fx.categories.disable(old.id)
        val m = opened()

        assertEquals(listOf("餐飲", "交通"), labels(m.categoryOptions))
        assertEquals(listOf(fx.food.id, taxi.id), m.categoryOptions.map { it.id })

        m.setType(TransactionType.INCOME)

        assertEquals(listOf("薪資"), labels(m.categoryOptions))
    }

    @Test
    fun theTransferHasNoCategoryOptions() {
        val m = opened()
        m.setType(TransactionType.TRANSFER)

        assertTrue(m.categoryOptions.isEmpty())
    }

    @Test
    fun thePeriodOptionsAreDailyWeeklyMonthlyYearlyEveryNDays() {
        val m = opened()

        assertEquals(listOf("每日", "每週", "每月", "每年", "每 N 天"), labels(m.periodOptions))
        assertEquals(
            listOf(RecurringPeriod.DAILY, RecurringPeriod.WEEKLY, RecurringPeriod.MONTHLY, RecurringPeriod.YEARLY, RecurringPeriod.EVERY_N_DAYS),
            m.periodOptions.map { RecurringPeriod.valueOf(it.id) },
        )
    }

    // 切換類型與轉帳帳戶

    @Test
    fun switchingTheTypeClearsTheAccountAndCategoryFields() {
        val m = opened()
        m.fillExpense()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(fx.bank.id)
        m.selectToAccount(fx.cash.id)

        m.setType(TransactionType.INCOME)

        val form = m.state.form
        assertEquals(TransactionType.INCOME, form.type)
        assertNull(form.accountId)
        assertNull(form.toAccountId)
        assertNull(form.categoryId)
        assertEquals("300", form.amountText)
        assertEquals(RecurringPeriod.MONTHLY, form.period)
        assertEquals(CalendarDate(2027, 3, 1), form.startDate)
    }

    @Test
    fun theTransferTargetOptionsDoNotContainTheSource() {
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(fx.bank.id)

        assertEquals(listOf(fx.cash.id), m.toAccountOptions.map { it.id })
        assertTrue(m.accountOptions.map { it.id }.containsAll(listOf(fx.bank.id, fx.cash.id)))
    }

    @Test
    fun choosingTheCurrentTargetAsTheSourceClearsTheTarget() {
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(fx.bank.id)
        m.selectToAccount(fx.cash.id)

        m.selectAccount(fx.cash.id)

        assertEquals(fx.cash.id, m.state.form.accountId)
        assertNull(m.state.form.toAccountId)
    }

    @Test
    fun choosingAnotherSourceKeepsTheTarget() {
        val third = fx.accounts.create("郵局", AccountType.CURRENT, 0)
        val m = opened()
        m.setType(TransactionType.TRANSFER)
        m.selectAccount(fx.bank.id)
        m.selectToAccount(fx.cash.id)

        m.selectAccount(third.id)

        assertEquals(fx.cash.id, m.state.form.toAccountId)
    }

    @Test
    fun anOptionThatIsNotInTheListIsNotSelected() {
        val m = opened()

        m.selectAccount("account-unknown")
        m.selectCategory("category-unknown")

        assertNull(m.state.form.accountId)
        assertNull(m.state.form.categoryId)
    }

    // 編輯：類型與起始日

    @Test
    fun inEditTheTypeCannotChange() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = opened(rule.id)

        assertFalse(m.typeEnabled)
        assertEquals("建立後不可更改類型", m.typeDisabledTitle)
        m.setType(TransactionType.INCOME)

        assertEquals(TransactionType.EXPENSE, m.state.form.type)
        assertEquals(fx.bank.id, m.state.form.accountId)
    }

    @Test
    fun inAddTheTypeCanChange() {
        val m = opened()

        assertTrue(m.typeEnabled)
        assertNull(m.typeDisabledTitle)
    }

    @Test
    fun theStartDateIsOffAfterTheRuleGeneratedARecord() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, today))
        val m = opened(rule.id)

        assertFalse(m.startDateEnabled)
        assertEquals("已產生紀錄，不可更改起始日", m.startDateDisabledTitle)
        m.selectStartDate(CalendarDate(2027, 5, 1))

        assertEquals(today, m.state.form.startDate)
    }

    @Test
    fun theStartDateIsOnWhileTheRuleGeneratedNothing() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = opened(rule.id)

        assertTrue(m.startDateEnabled)
        assertNull(m.startDateDisabledTitle)
        m.selectStartDate(CalendarDate(2027, 5, 1))

        assertEquals(CalendarDate(2027, 5, 1), m.state.form.startDate)
    }

    // 編輯：已封存帳戶與已停用分類

    @Test
    fun anArchivedAccountOfTheRuleShowsWithTheArchivedMarkAndTheHint() {
        val old = fx.accounts.create("舊錢包", AccountType.CASH, 0)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow).copy(accountId = old.id))
        fx.accounts.archive(old.id)
        val other = fx.accounts.create("另一舊帳戶", AccountType.CASH, 0)
        fx.accounts.archive(other.id)
        val m = opened(rule.id)

        assertEquals(old.id, m.state.form.accountId)
        assertEquals("舊錢包（已封存）", m.accountOptions.first { it.id == old.id }.label)
        assertEquals(
            "此規則在還原此帳戶或改選其他帳戶前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄",
            m.accountHint,
        )
        assertEquals(setOf(old.id, fx.bank.id, fx.cash.id), m.accountOptions.map { it.id }.toSet())
        assertTrue(m.accountFieldEnabled)
        assertNull(m.noAccountsHint)
    }

    @Test
    fun theArchivedHintGoesAwayWhenAnotherAccountIsChosen() {
        val old = fx.accounts.create("舊錢包", AccountType.CASH, 0)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow).copy(accountId = old.id))
        fx.accounts.archive(old.id)
        val m = opened(rule.id)

        m.selectAccount(fx.bank.id)

        assertNull(m.accountHint)
    }

    @Test
    fun anActiveAccountShowsNoMarkAndNoHint() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = opened(rule.id)

        assertNull(m.accountHint)
        assertEquals(listOf("現金", "活存").toSet(), labels(m.accountOptions).toSet())
    }

    @Test
    fun theArchivedAccountsOfATransferShowWithTheMarkAndTheHintEach() {
        val src = fx.accounts.create("舊轉出", AccountType.CASH, 0)
        val dst = fx.accounts.create("舊轉入", AccountType.CASH, 0)
        val rule = createRule(fx.transfer(RecurringPeriod.WEEKLY, tomorrow).copy(accountId = src.id, toAccountId = dst.id))
        fx.accounts.archive(src.id)
        fx.accounts.archive(dst.id)
        val m = opened(rule.id)

        assertEquals("舊轉出（已封存）", m.accountOptions.first { it.id == src.id }.label)
        assertEquals("舊轉入（已封存）", m.toAccountOptions.first { it.id == dst.id }.label)
        assertNotNull(m.accountHint)
        assertNotNull(m.toAccountHint)
        assertTrue(m.toAccountOptions.none { it.id == src.id })
    }

    @Test
    fun aDisabledCategoryOfTheRuleShowsWithTheDisabledMarkAndTheHint() {
        val old = fx.categories.add(CategoryType.EXPENSE, "舊分類")
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow).copy(categoryId = old.id))
        fx.categories.disable(old.id)
        val other = fx.categories.add(CategoryType.EXPENSE, "另一舊分類")
        fx.categories.disable(other.id)
        val m = opened(rule.id)

        assertEquals(old.id, m.state.form.categoryId)
        assertEquals("舊分類（已停用）", m.categoryOptions.first { it.id == old.id }.label)
        assertEquals(
            "此規則在啟用此分類或改選其他分類前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄",
            m.categoryHint,
        )
        assertEquals(setOf(fx.food.id, old.id), m.categoryOptions.map { it.id }.toSet())
        assertNull(m.noCategoriesHint)

        m.selectCategory(fx.food.id)

        assertNull(m.categoryHint)
    }

    // 無可用帳戶、分類

    @Test
    fun withoutAnyActiveAccountTheHintAndTheLinkShowAndSaveIsOff() {
        fx.accounts.archive(fx.bank.id)
        fx.accounts.archive(fx.cash.id)
        val m = opened()
        m.fillExpense()

        assertEquals("尚無可用帳戶，請先新增帳戶。", m.noAccountsHint)
        assertEquals("前往新增帳戶", m.addAccountLinkLabel)
        assertFalse(m.accountFieldEnabled)
        assertFalse(m.canSave)
    }

    @Test
    fun aTransferWithFewerThanTwoActiveAccountsShowsTheHint() {
        fx.accounts.archive(fx.cash.id)
        val m = opened()
        m.setType(TransactionType.TRANSFER)

        assertEquals("尚無可用帳戶，請先新增帳戶。", m.noAccountsHint)
        assertFalse(m.accountFieldEnabled)

        m.setType(TransactionType.EXPENSE)

        assertNull(m.noAccountsHint)
    }

    @Test
    fun anEditedRuleWithAnArchivedAccountDoesNotShowTheNoAccountHint() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        fx.accounts.archive(fx.bank.id)
        fx.accounts.archive(fx.cash.id)
        val m = opened(rule.id)

        assertNull(m.noAccountsHint)
        assertTrue(m.accountFieldEnabled)
        assertTrue(m.canSave)
    }

    @Test
    fun withoutAnEnabledCategoryOfTheTypeTheHintAndTheLinkShow() {
        fx.categories.disable(fx.food.id)
        val m = opened()
        m.setAmount("300")

        assertEquals("尚無可用分類，請先新增分類。", m.noCategoriesHint)
        assertEquals("前往新增分類", m.addCategoryLinkLabel)
        assertFalse(m.categoryFieldEnabled)
        assertFalse(m.canSave)

        m.setType(TransactionType.INCOME)

        assertNull(m.noCategoriesHint)
    }

    @Test
    fun theTransferNeverShowsTheNoCategoryHint() {
        fx.categories.disable(fx.food.id)
        fx.categories.disable(fx.salary.id)
        val m = opened()
        m.setType(TransactionType.TRANSFER)

        assertNull(m.noCategoriesHint)
    }

    @Test
    fun anEditedRuleWithADisabledCategoryDoesNotShowTheNoCategoryHint() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        fx.categories.disable(fx.food.id)
        val m = opened(rule.id)

        assertNull(m.noCategoriesHint)
        assertTrue(m.categoryFieldEnabled)
        assertTrue(m.canSave)
    }

    @Test
    fun theAccountLinkLeavesTheFormToTheAccountAddForm() {
        fx.accounts.archive(fx.bank.id)
        fx.accounts.archive(fx.cash.id)
        val m = opened()

        assertEquals(FormLink.ToAddAccount, m.tapAddAccountLink())
    }

    @Test
    fun theCategoryLinkLeavesTheFormToTheCategoryListWithTheCurrentType() {
        fx.categories.disable(fx.food.id)
        fx.categories.disable(fx.salary.id)
        val m = opened()

        assertEquals(FormLink.ToAddCategory(CategoryType.EXPENSE), m.tapAddCategoryLink())

        m.setType(TransactionType.INCOME)

        assertEquals(FormLink.ToAddCategory(CategoryType.INCOME), m.tapAddCategoryLink())
    }

    @Test
    fun aLinkThatTheFormDoesNotShowLeavesNothing() {
        val m = opened()

        assertNull(m.tapAddAccountLink())
        assertNull(m.tapAddCategoryLink())
    }

    // 驗證訊息

    @Test
    fun theAmountMissingGivesThePromptAndIsNotShown() {
        val m = opened()

        assertEquals("請輸入金額。", m.check.messages[RecurringField.Amount])
        assertNull(m.shownError(RecurringField.Amount))
        m.setAmount("   ")
        assertEquals("請輸入金額。", m.check.messages[RecurringField.Amount])
    }

    @Test
    fun anAmountBelowOneOrWithDecimalsGivesTheIntegerMessage() {
        val m = opened()
        // Stage 3: the decimal places are checked by the currency of the account, so a TWD account is chosen first.
        m.selectAccount(fx.bank.id)

        listOf("0", "-5", "1.5", "abc", "０").forEach { text ->
            m.setAmount(text)
            assertEquals("金額須為大於 0 的整數。", m.shownError(RecurringField.Amount), text)
        }
    }

    @Test
    fun anAmountAboveTheLimitGivesTheLimitMessage() {
        val m = opened()

        m.setAmount("1000000000")
        assertEquals("金額不可超過 999,999,999。", m.shownError(RecurringField.Amount))
        m.setAmount("99999999999999999999")
        assertEquals("金額不可超過 999,999,999。", m.shownError(RecurringField.Amount))
    }

    @Test
    fun theAmountBoundariesOneAndTheLimitAreValid() {
        val m = opened()

        m.setAmount("1")
        assertNull(m.check.messages[RecurringField.Amount])
        m.setAmount("999999999")
        assertNull(m.check.messages[RecurringField.Amount])
        m.setAmount("999,999,999")
        assertNull(m.check.messages[RecurringField.Amount])
    }

    @Test
    fun eachMissingSelectionGivesItsPromptAndIsNotShown() {
        val m = opened()

        assertEquals("請選擇帳戶。", m.check.messages[RecurringField.Account])
        assertEquals("請選擇分類。", m.check.messages[RecurringField.Category])
        assertEquals("請選擇週期。", m.check.messages[RecurringField.Period])
        assertEquals("請選擇起始日。", m.check.messages[RecurringField.StartDate])
        assertEquals(
            setOf(
                RecurringField.Amount, RecurringField.Account, RecurringField.Category,
                RecurringField.Period, RecurringField.StartDate,
            ),
            m.check.missing,
        )
        RecurringField.entries.forEach { assertNull(m.shownError(it), it.name) }
        assertFalse(m.canSave)
    }

    @Test
    fun aTransferAsksForTheSourceAndTheTargetAndNoCategory() {
        val m = opened()
        m.setType(TransactionType.TRANSFER)

        assertEquals("請選擇轉出帳戶。", m.check.messages[RecurringField.Account])
        assertEquals("請選擇轉入帳戶。", m.check.messages[RecurringField.ToAccount])
        assertNull(m.check.messages[RecurringField.Category])
    }

    @Test
    fun theNoteAtTheLimitIsValidAndOneMoreCharacterGivesTheMessage() {
        val m = opened()

        m.setNote("字".repeat(100))
        assertNull(m.check.messages[RecurringField.Note])
        m.setNote("字".repeat(101))
        assertEquals("備註不可超過 100 字", m.shownError(RecurringField.Note))
        assertEquals("字".repeat(101), m.state.form.note)
    }

    @Test
    fun aShownMessageTurnsSaveOffEvenWhenEveryFieldIsFilled() {
        val m = opened()
        m.fillExpense()
        assertTrue(m.canSave)

        m.setNote("字".repeat(101))

        assertFalse(m.canSave)
        assertNull(m.beginSave())
    }

    // 起始日

    @Test
    fun aNewlyPickedDateEarlierThanTodayGivesTheMessage() {
        val m = opened()
        m.fillExpense(start = yesterday)

        assertEquals("起始日不可早於今天", m.shownError(RecurringField.StartDate))
        assertFalse(m.canSave)
    }

    @Test
    fun todayAndLaterDatesAreValidForANewRule() {
        val m = opened()
        m.fillExpense(start = today)
        assertNull(m.check.messages[RecurringField.StartDate])

        m.selectStartDate(tomorrow)
        assertNull(m.check.messages[RecurringField.StartDate])
    }

    @Test
    fun anEditedRuleThatKeepsAnEarlierOriginalDateCanBeSaved() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val original = rule.startDate
        fx.today = CalendarDate(2027, 2, 25)
        val m = opened(rule.id)

        assertEquals(original, m.state.form.startDate)
        assertTrue(m.state.form.startDate!! < fx.today)
        assertNull(m.shownError(RecurringField.StartDate))
        assertTrue(m.canSave)
    }

    @Test
    fun anEditedRuleThatPicksAnotherEarlierDateGivesTheMessage() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        fx.today = CalendarDate(2027, 2, 25)
        val m = opened(rule.id)

        m.selectStartDate(CalendarDate(2027, 2, 22))

        assertEquals("起始日不可早於今天", m.shownError(RecurringField.StartDate))
        assertFalse(m.canSave)
    }

    @Test
    fun anEditedRuleThatPicksALaterDateOrTheOriginalAgainIsValid() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val original = rule.startDate
        fx.today = CalendarDate(2027, 2, 25)
        val m = opened(rule.id)

        m.selectStartDate(CalendarDate(2027, 3, 5))
        assertNull(m.shownError(RecurringField.StartDate))
        m.selectStartDate(original)
        assertNull(m.shownError(RecurringField.StartDate))
    }

    // 取消、返回與捨棄變更

    @Test
    fun cancelOfAnUnchangedFormLeaves() {
        val m = opened()

        assertEquals(FormCancelResult.Leave, m.tapCancel())
        assertFalse(m.state.discardDialogOpen)
    }

    @Test
    fun cancelOfAnUnchangedEditFormLeaves() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = opened(rule.id)

        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun cancelOfAChangedFormOpensTheDiscardDialog() {
        val m = opened()
        m.setNote("備註")

        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
        assertTrue(m.state.discardDialogOpen)
    }

    @Test
    fun cancelOfAChangedEditFormOpensTheDiscardDialog() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = opened(rule.id)
        m.setAmount("999")

        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
    }

    @Test
    fun changingAFieldBackToItsOriginalValueCountsAsUnchanged() {
        val m = opened()
        m.setNote("備註")
        m.setNote("")

        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun theDiscardDialogHasTheTextOfThePageDocument() {
        assertEquals("捨棄變更", RecurringFormModel.DISCARD_TITLE)
        assertEquals("尚有未儲存的變更，是否確認離開？", RecurringFormModel.DISCARD_BODY)
        assertEquals("取消", RecurringFormModel.DISCARD_CANCEL_LABEL)
        assertEquals("確認", RecurringFormModel.DISCARD_CONFIRM_LABEL)
    }

    @Test
    fun cancelInTheDiscardDialogClosesItAndStaysOnTheFormWithTheInput() {
        val m = opened()
        m.setNote("備註")
        m.tapCancel()

        m.cancelDiscard()

        assertFalse(m.state.discardDialogOpen)
        assertEquals("備註", m.state.form.note)
    }

    @Test
    fun confirmInTheDiscardDialogLeavesWithoutSaving() {
        val m = opened()
        m.fillExpense(start = tomorrow)
        m.tapCancel()

        assertTrue(m.confirmDiscard())
        assertTrue(fx.ruleRepo.getAll().isEmpty())
    }

    @Test
    fun confirmDoesNothingWhenNoDialogIsOpen() {
        val m = opened()
        m.setNote("備註")

        assertFalse(m.confirmDiscard())
    }

    @Test
    fun cancelDuringTheEditLoadLeavesAtOnce() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = model(rule.id)
        m.open()

        assertEquals(FormCancelResult.Leave, m.tapCancel())
    }

    @Test
    fun cancelDuringASaveDoesNothing() {
        val m = opened()
        m.fillExpense()
        assertNotNull(m.beginSave())

        assertEquals(FormCancelResult.Ignored, m.tapCancel())
        assertFalse(m.state.discardDialogOpen)
        assertFalse(m.confirmDiscard())
    }

    // 儲存：由上而下的情境

    @Test
    fun savingARuleThatNoLongerExistsGoesBackWithTheError() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = opened(rule.id)
        fx.ruleRepo.delete(rule.id)

        assertEquals(RecurringSaveOutcome.GoBack("儲存失敗，此週期紀錄規則已不存在。"), m.saveNow())
        assertFalse(m.state.saving)
    }

    @Test
    fun theMissingRuleIsCheckedBeforeTheArchivedAccount() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val other = fx.accounts.create("郵局", AccountType.CURRENT, 0)
        val m = opened(rule.id)
        m.selectAccount(other.id)
        fx.accounts.archive(other.id)
        fx.ruleRepo.delete(rule.id)

        assertEquals(RecurringSaveOutcome.GoBack("儲存失敗，此週期紀錄規則已不存在。"), m.saveNow())
    }

    @Test
    fun anAccountArchivedBeforeTheSaveStaysOnTheFormClearsTheFieldAndKeepsTheInput() {
        val m = opened()
        m.fillExpense()
        fx.accounts.archive(fx.bank.id)

        val outcome = m.saveNow()

        assertEquals(
            RecurringSaveOutcome.Stay("儲存失敗，帳戶(活存)已封存，請重新選擇。", setOf(RecurringField.Account)),
            outcome,
        )
        assertNull(m.state.form.accountId)
        assertEquals("300", m.state.form.amountText)
        assertEquals(fx.food.id, m.state.form.categoryId)
        assertEquals(RecurringPeriod.MONTHLY, m.state.form.period)
        assertEquals(CalendarDate(2027, 3, 1), m.state.form.startDate)
        assertFalse(m.state.saving)
        assertTrue(fx.ruleRepo.getAll().isEmpty())
    }

    @Test
    fun aTargetAccountArchivedBeforeTheSaveClearsTheTargetField() {
        val m = opened()
        m.fillTransfer(start = tomorrow)
        fx.accounts.archive(fx.cash.id)

        assertEquals(
            RecurringSaveOutcome.Stay("儲存失敗，帳戶(現金)已封存，請重新選擇。", setOf(RecurringField.ToAccount)),
            m.saveNow(),
        )
        assertNull(m.state.form.toAccountId)
        assertEquals(fx.bank.id, m.state.form.accountId)
    }

    @Test
    fun whenBothAccountsAreArchivedTheSourceIsReportedFirst() {
        val m = opened()
        m.fillTransfer(start = tomorrow)
        fx.accounts.archive(fx.cash.id)
        fx.accounts.archive(fx.bank.id)

        assertEquals(
            RecurringSaveOutcome.Stay("儲存失敗，帳戶(活存)已封存，請重新選擇。", setOf(RecurringField.Account)),
            m.saveNow(),
        )
    }

    @Test
    fun aCategoryDisabledBeforeTheSaveStaysOnTheFormAndClearsTheField() {
        val m = opened()
        m.fillExpense()
        fx.categories.disable(fx.food.id)

        assertEquals(
            RecurringSaveOutcome.Stay("儲存失敗，分類(餐飲)已停用，請重新選擇。", setOf(RecurringField.Category)),
            m.saveNow(),
        )
        assertNull(m.state.form.categoryId)
        assertEquals(fx.bank.id, m.state.form.accountId)
        assertEquals("300", m.state.form.amountText)
    }

    @Test
    fun theArchivedAccountIsCheckedBeforeTheDisabledCategory() {
        val m = opened()
        m.fillExpense()
        fx.accounts.archive(fx.bank.id)
        fx.categories.disable(fx.food.id)

        assertEquals(
            RecurringSaveOutcome.Stay("儲存失敗，帳戶(活存)已封存，請重新選擇。", setOf(RecurringField.Account)),
            m.saveNow(),
        )
    }

    @Test
    fun aWriteFailureStaysOnTheFormKeepsTheInputAndCanBeRetried() {
        val m = opened()
        m.fillExpense()
        flakyRules.failWrites = true

        assertEquals(RecurringSaveOutcome.Stay("儲存失敗，請重新操作。"), m.saveNow())
        assertEquals("300", m.state.form.amountText)
        assertEquals(fx.bank.id, m.state.form.accountId)
        assertFalse(m.state.saving)
        assertTrue(fx.ruleRepo.getAll().isEmpty())

        flakyRules.failWrites = false

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則。"), m.saveNow())
    }

    @Test
    fun aFailureThatTheModelDidNotCatchStaysOnTheFormToo() {
        val m = opened()
        m.fillExpense()
        assertNotNull(m.beginSave())

        val outcome = m.finishSave(m.saveFailedOutcome())

        assertEquals(RecurringSaveOutcome.Stay("儲存失敗，請重新操作。"), outcome)
        assertFalse(m.state.saving)
        assertNotNull(m.beginSave())
    }

    @Test
    fun aCancelledSaveIsNotShownAsAFailure() {
        val m = opened()
        m.fillExpense()
        flakyRules.cancelWrites = true
        val request = assertNotNull(m.beginSave())

        assertFailsWith<CancellationException> { m.performSave(request) }
    }

    @Test
    fun aNewRuleThatStartsTodayGeneratesTheRecordOfTodayAndSaysSo() {
        val m = opened()
        m.fillExpense(start = today, amount = "250")
        m.setNote("早餐")

        assertEquals(
            RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則，並產生 1 筆紀錄。"),
            m.saveNow(),
        )
        val rule = fx.ruleRepo.getAll().single()
        assertEquals(250, rule.amount)
        assertEquals("早餐", rule.note)
        assertEquals(RecurringPeriod.MONTHLY, rule.period)
        val record = fx.records().single()
        assertEquals(today, record.date)
        assertEquals("早餐", record.note)
        assertEquals(250, record.amount)
    }

    @Test
    fun aNewRuleThatStartsLaterGeneratesNothing() {
        val m = opened()
        m.fillExpense(start = tomorrow)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，已建立此週期紀錄規則。"), m.saveNow())
        assertEquals(1, fx.ruleRepo.getAll().size)
        assertTrue(fx.records().isEmpty())
    }

    @Test
    fun aNewIncomeAndATransferRuleAreSavedWithTheirOwnFields() {
        val income = opened()
        income.setType(TransactionType.INCOME)
        income.setAmount("50000")
        income.selectAccount(fx.bank.id)
        income.selectCategory(fx.salary.id)
        income.selectPeriod(RecurringPeriod.MONTHLY)
        income.selectStartDate(tomorrow)
        assertTrue(income.saveNow() is RecurringSaveOutcome.Saved)

        val transfer = opened()
        transfer.fillTransfer(start = tomorrow, amount = "1000", period = RecurringPeriod.YEARLY)
        assertTrue(transfer.saveNow() is RecurringSaveOutcome.Saved)

        val saved = fx.ruleRepo.getAll()
        assertEquals(TransactionType.INCOME, saved[0].type)
        assertEquals(fx.salary.id, saved[0].categoryId)
        assertEquals(TransactionType.TRANSFER, saved[1].type)
        assertEquals(fx.cash.id, saved[1].toAccountId)
        assertNull(saved[1].categoryId)
    }

    @Test
    fun anEditedRuleThatIsActiveStartsTodayAndGeneratedNothingGeneratesTheRecordOfToday() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = opened(rule.id)
        m.selectStartDate(today)
        m.setAmount("800")

        assertEquals(
            RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新，並產生 1 筆紀錄。"),
            m.saveNow(),
        )
        assertEquals(today, fx.records().single().date)
        assertEquals(800, fx.ruleRepo.get(rule.id)!!.amount)
    }

    @Test
    fun anEditedRuleOfAnotherKindUpdatesWithoutARecord() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = opened(rule.id)
        m.setAmount("900")

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        assertTrue(fx.records().isEmpty())
        assertEquals(900, fx.ruleRepo.get(rule.id)!!.amount)
    }

    @Test
    fun anEditedRuleThatKeepsAnEarlierStartDateSavesWithoutARecord() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val original = rule.startDate
        fx.today = CalendarDate(2027, 2, 25)
        val m = opened(rule.id)
        m.setNote("改備註")

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        assertEquals(original, fx.ruleRepo.get(rule.id)!!.startDate)
        assertEquals("改備註", fx.ruleRepo.get(rule.id)!!.note)
        assertTrue(fx.records().isEmpty())
    }

    @Test
    fun aPausedRuleThatStartsTodayGeneratesNothing() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        fx.recurring.pause(rule.id)
        val m = opened(rule.id)
        m.selectStartDate(today)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        assertTrue(fx.records().isEmpty())
        assertEquals(RecurringState.PAUSED, fx.ruleRepo.get(rule.id)!!.state)
    }

    @Test
    fun anEditedRuleWithAnArchivedAccountSavesWithoutChangingThatFieldAndGeneratesNothing() {
        val old = fx.accounts.create("舊錢包", AccountType.CASH, 0)
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow).copy(accountId = old.id))
        fx.accounts.archive(old.id)
        val m = opened(rule.id)
        m.selectStartDate(today)
        m.setAmount("700")

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        assertEquals(old.id, fx.ruleRepo.get(rule.id)!!.accountId)
        assertEquals(700, fx.ruleRepo.get(rule.id)!!.amount)
        assertTrue(fx.records().isEmpty())
    }

    @Test
    fun anEditedRuleWithADisabledCategorySavesWithoutChangingThatFieldAndGeneratesNothing() {
        val old = fx.categories.add(CategoryType.EXPENSE, "舊分類")
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow).copy(categoryId = old.id))
        fx.categories.disable(old.id)
        val m = opened(rule.id)
        m.selectStartDate(today)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        assertEquals(old.id, fx.ruleRepo.get(rule.id)!!.categoryId)
        assertTrue(fx.records().isEmpty())
    }

    @Test
    fun anEditedTransferWithAnArchivedAccountSavesWithoutChangingIt() {
        val src = fx.accounts.create("舊轉出", AccountType.CASH, 0)
        val rule = createRule(fx.transfer(RecurringPeriod.WEEKLY, tomorrow).copy(accountId = src.id))
        fx.accounts.archive(src.id)
        val m = opened(rule.id)
        m.setAmount("1500")

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        assertEquals(src.id, fx.ruleRepo.get(rule.id)!!.accountId)
    }

    @Test
    fun anEditedTransferWithAnArchivedTargetSavesWithoutChangingIt() {
        val dst = fx.accounts.create("舊轉入", AccountType.CASH, 0)
        val rule = createRule(fx.transfer(RecurringPeriod.WEEKLY, tomorrow).copy(toAccountId = dst.id))
        fx.accounts.archive(dst.id)
        val m = opened(rule.id)
        m.setAmount("1500")

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        assertEquals(dst.id, fx.ruleRepo.get(rule.id)!!.toAccountId)
        assertTrue(fx.records().isEmpty())
    }

    @Test
    fun theArchivedTargetOfATransferRuleIsNotAnOptionOfTheSourceField() {
        val dst = fx.accounts.create("舊轉入", AccountType.CASH, 0)
        val rule = createRule(fx.transfer(RecurringPeriod.WEEKLY, tomorrow).copy(toAccountId = dst.id))
        fx.accounts.archive(dst.id)
        val m = opened(rule.id)

        assertEquals(setOf(fx.bank.id, fx.cash.id), m.accountOptions.map { it.id }.toSet())
        assertEquals(setOf(dst.id, fx.cash.id), m.toAccountOptions.map { it.id }.toSet())

        m.selectAccount(dst.id)

        assertEquals(fx.bank.id, m.state.form.accountId)
        assertEquals(dst.id, m.state.form.toAccountId)
    }

    @Test
    fun theArchivedSourceOfATransferRuleIsNotAnOptionOfTheTargetField() {
        val src = fx.accounts.create("舊轉出", AccountType.CASH, 0)
        val rule = createRule(fx.transfer(RecurringPeriod.WEEKLY, tomorrow).copy(accountId = src.id))
        fx.accounts.archive(src.id)
        val m = opened(rule.id)

        assertEquals(setOf(src.id, fx.bank.id, fx.cash.id), m.accountOptions.map { it.id }.toSet())
        assertEquals(setOf(fx.bank.id, fx.cash.id), m.toAccountOptions.map { it.id }.toSet())

        m.selectAccount(fx.bank.id)

        assertEquals(setOf(fx.cash.id), m.toAccountOptions.map { it.id }.toSet())
    }

    @Test
    fun anArchivedOwnSourceAccountPickedAsTheTargetIsRefusedAtSave() {
        val dst = fx.accounts.create("舊轉入", AccountType.CASH, 0)
        val rule = createRule(fx.transfer(RecurringPeriod.WEEKLY, tomorrow).copy(toAccountId = dst.id))
        fx.accounts.archive(dst.id)
        val m = opened(rule.id)
        m.selectAccount(fx.cash.id)
        m.selectToAccount(fx.bank.id)
        fx.accounts.archive(fx.bank.id)

        assertEquals(
            RecurringSaveOutcome.Stay("儲存失敗，帳戶(活存)已封存，請重新選擇。", setOf(RecurringField.ToAccount)),
            m.saveNow(),
        )
    }

    @Test
    fun pickingAnotherArchivedAccountInEditStillGivesTheArchivedError() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val other = fx.accounts.create("郵局", AccountType.CURRENT, 0)
        val m = opened(rule.id)
        m.selectAccount(other.id)
        fx.accounts.archive(other.id)

        assertEquals(
            RecurringSaveOutcome.Stay("儲存失敗，帳戶(郵局)已封存，請重新選擇。", setOf(RecurringField.Account)),
            m.saveNow(),
        )
    }

    @Test
    fun afterACatchUpGeneratedARecordTheSaveKeepsTheStoredStartDateAndGeneratesNothing() {
        // The rule starts on 02/25. On 02/26 the app is opened, the edit form opens, and then a catch-up runs.
        val rule = createRule(fx.expense(RecurringPeriod.DAILY, CalendarDate(2027, 2, 25)))
        fx.today = CalendarDate(2027, 2, 26)
        val m = opened(rule.id)
        assertTrue(m.startDateEnabled)
        val done = fx.recurring.catchUp(fx.today)
        assertEquals(com.accountingapp.domain.recurring.CatchUpResult.Done(2), done)
        val recordsBefore = fx.records().size
        m.selectStartDate(CalendarDate(2027, 3, 10))
        m.setAmount("999")

        assertTrue(m.startDateEnabled)
        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        val stored = fx.ruleRepo.get(rule.id)!!
        assertEquals(CalendarDate(2027, 2, 25), stored.startDate)
        assertEquals(999, stored.amount)
        assertEquals(recordsBefore, fx.records().size)
    }

    @Test
    fun afterACatchUpAFormThatPicksTheStartDateOfTodayDoesNotGenerateAgain() {
        val rule = createRule(fx.expense(RecurringPeriod.DAILY, CalendarDate(2027, 2, 25)))
        fx.today = CalendarDate(2027, 2, 26)
        val m = opened(rule.id)
        fx.recurring.catchUp(fx.today)
        val recordsBefore = fx.records().size
        m.selectStartDate(fx.today)

        assertEquals(RecurringSaveOutcome.Saved("儲存成功，此週期紀錄規則已更新。"), m.saveNow())
        assertEquals(recordsBefore, fx.records().size)
        assertEquals(CalendarDate(2027, 2, 25), fx.ruleRepo.get(rule.id)!!.startDate)
    }

    // 儲存：防重複點擊

    @Test
    fun saveIsRefusedUntilTheFormCanBeSaved() {
        val m = opened()

        assertNull(m.beginSave())
        assertFalse(m.state.saving)
    }

    @Test
    fun aSecondSaveTapDuringTheSaveStartsNothing() {
        val m = opened()
        m.fillExpense(start = today)
        val first = assertNotNull(m.beginSave())

        assertTrue(m.state.saving)
        assertNull(m.beginSave())

        m.finishSave(m.performSave(first))
        assertEquals(1, fx.ruleRepo.getAll().size)
    }

    @Test
    fun aSaveTapAfterASuccessfulSaveStartsNothing() {
        val m = opened()
        m.fillExpense(start = today)
        m.saveNow()

        assertFalse(m.state.saving)
        assertNull(m.beginSave())
        assertEquals(1, fx.ruleRepo.getAll().size)
        assertEquals(1, fx.records().size)
    }

    @Test
    fun aSaveTapAfterTheRuleWasGoneStartsNothing() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = opened(rule.id)
        fx.ruleRepo.delete(rule.id)
        m.saveNow()

        assertNull(m.beginSave())
    }

    @Test
    fun saveCanBeTappedAgainAfterAFailureThatStaysOnTheForm() {
        val m = opened()
        m.fillExpense()
        fx.accounts.archive(fx.bank.id)
        m.saveNow()

        m.selectAccount(fx.cash.id)

        assertNotNull(m.beginSave())
    }

    @Test
    fun theFieldsAreLockedWhileTheFormSaves() {
        val m = opened()
        m.fillExpense()
        assertNotNull(m.beginSave())

        m.setAmount("1")
        m.setNote("x")
        m.selectAccount(fx.cash.id)
        m.setType(TransactionType.INCOME)

        assertEquals("300", m.state.form.amountText)
        assertEquals("", m.state.form.note)
        assertEquals(fx.bank.id, m.state.form.accountId)
        assertEquals(TransactionType.EXPENSE, m.state.form.type)
        assertFalse(m.canSave)
    }

    // 畫面快照 (the immutable value that the screen draws after each edit)

    @Test
    fun theViewAfterTheTransferTapShowsTheTransferFieldsAndANewValue() {
        val m = opened()
        val before = m.view()

        m.setType(TransactionType.TRANSFER)
        m.selectAccount(fx.bank.id)
        val after = m.view()

        assertNotEquals(before, after)
        // the earlier view is a separate value: the later edit does not change it
        assertEquals(TransactionType.EXPENSE, before.form.type)
        assertTrue(before.showsCategory)
        assertFalse(before.showsToAccount)
        assertEquals(TransactionType.TRANSFER, after.form.type)
        assertTrue(after.showsToAccount)
        assertFalse(after.showsCategory)
        assertEquals("轉出帳戶 *", after.accountLabel)
        assertEquals("請選擇轉出帳戶", after.accountPlaceholder)
        assertTrue(after.accountOptions.any { it.id == fx.bank.id })
        assertEquals(listOf(fx.cash.id), after.toAccountOptions.map { it.id })
    }

    @Test
    fun theViewOfAnExpenseShowsTheAccountAndCategoryFields() {
        val view = opened().view()

        assertFalse(view.showsToAccount)
        assertTrue(view.showsCategory)
        assertEquals("帳戶 *", view.accountLabel)
        assertEquals("請選擇帳戶", view.accountPlaceholder)
    }

    @Test
    fun theViewHoldsTheTypedAmountAndNoteInFull() {
        val m = opened()

        m.setAmount("999999999")
        m.setNote("每月房租")
        val view = m.view()

        assertEquals("999999999", view.form.amountText)
        assertEquals("每月房租", view.form.note)
    }

    @Test
    fun theViewOfANewFormShowsNoMessageUnderTheFieldsThatAreNotFilled() {
        assertTrue(opened().view().errors.isEmpty())
    }

    @Test
    fun theViewShowsTheAmountMessageForZero() {
        val m = opened()

        m.setAmount("0")

        assertEquals(
            mapOf(RecurringField.Amount to "金額須為大於 0 的整數。"),
            m.view().errors,
        )
    }

    @Test
    fun theViewTurnsSaveOnWhenEveryRequiredFieldIsFilled() {
        val m = opened()
        assertFalse(m.view().canSave)

        m.fillExpense()

        assertTrue(m.view().canSave)
    }

    @Test
    fun theViewDrawsSaveDisabledWhileTheFormCannotBeSaved() {
        val m = opened()

        assertEquals(SaveButtonLook.DISABLED, m.view().saveButton)
    }

    @Test
    fun theViewDrawsSaveInNormalColoursButTakesNoTapWhileTheSaveRuns() {
        val m = opened()
        m.fillExpense()
        assertEquals(SaveButtonLook.ENABLED, m.view().saveButton)

        assertNotNull(m.beginSave())
        val during = m.view()

        assertEquals(SaveButtonLook.SAVING, during.saveButton)
        assertFalse(during.canSave)
        assertNull(m.beginSave())
    }

    @Test
    fun theViewOfTheEditFormLeavesTheLoadingStateAfterTheOptionsAreRead() {
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow))
        val m = model(rule.id)
        m.open()
        assertNull(m.finishRuleRead(m.readRule()))
        assertTrue(m.view().optionsLoading)

        m.finishOptionsRead(m.readOptions())
        val view = m.view()

        assertFalse(view.optionsLoading)
        assertTrue(view.accountFieldEnabled)
        assertTrue(view.categoryFieldEnabled)
        assertEquals(rule.accountId, view.form.accountId)
    }

    @Test
    fun theViewKeepsTheAmountAndTheDirtyStateAfterTheDiscardDialogIsCancelled() {
        val m = opened()
        m.setAmount("50")
        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
        assertTrue(m.view().discardDialogOpen)

        m.cancelDiscard()

        assertFalse(m.view().discardDialogOpen)
        assertEquals("50", m.view().form.amountText)
        assertEquals(FormCancelResult.ShowDiscardDialog, m.tapCancel())
    }

    @Test
    fun theViewOfAnIncomeShowsTheIncomeCategoriesAndThePeriods() {
        val m = opened()

        m.setType(TransactionType.INCOME)
        val view = m.view()

        assertTrue(view.showsCategory)
        assertEquals(listOf("薪資"), labels(view.categoryOptions))
        assertEquals(listOf("活存", "現金"), labels(view.accountOptions))
        assertEquals(listOf("每日", "每週", "每月", "每年", "每 N 天"), labels(view.periodOptions))
    }

    @Test
    fun theViewOfTheEditFormLocksTheType() {
        val m = opened(createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow)).id)

        val view = m.view()

        assertFalse(view.typeEnabled)
        assertEquals("建立後不可更改類型", view.typeDisabledTitle)
        assertTrue(view.startDateEnabled)
        assertNull(view.startDateDisabledTitle)
    }

    @Test
    fun theViewOfAnAddFormKeepsTheTypeOn() {
        val view = opened().view()

        assertTrue(view.typeEnabled)
        assertNull(view.typeDisabledTitle)
    }

    @Test
    fun theViewOfARuleThatGeneratedARecordLocksTheStartDate() {
        val m = opened(createRule(fx.expense(RecurringPeriod.MONTHLY, today)).id)

        val view = m.view()

        assertFalse(view.startDateEnabled)
        assertEquals("已產生紀錄，不可更改起始日", view.startDateDisabledTitle)
    }

    @Test
    fun theViewShowsTheArchivedHintOnlyUnderTheFieldOfTheArchivedAccount() {
        val src = fx.accounts.create("舊轉出", AccountType.CASH, 0)
        val dst = fx.accounts.create("舊轉入", AccountType.CASH, 0)
        val onlyTarget = createRule(fx.transfer(RecurringPeriod.WEEKLY, tomorrow).copy(accountId = fx.bank.id, toAccountId = dst.id))
        val onlySource = createRule(fx.transfer(RecurringPeriod.WEEKLY, tomorrow).copy(accountId = src.id, toAccountId = fx.cash.id))
        fx.accounts.archive(src.id)
        fx.accounts.archive(dst.id)
        val hint = "此規則在還原此帳戶或改選其他帳戶前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄"

        val targetView = opened(onlyTarget.id).view()
        val sourceView = opened(onlySource.id).view()

        assertNull(targetView.accountHint)
        assertEquals(hint, targetView.toAccountHint)
        assertEquals(hint, sourceView.accountHint)
        assertNull(sourceView.toAccountHint)
        assertNull(sourceView.categoryHint)
    }

    @Test
    fun theViewShowsTheDisabledCategoryHint() {
        val old = fx.categories.add(CategoryType.EXPENSE, "舊分類")
        val rule = createRule(fx.expense(RecurringPeriod.MONTHLY, tomorrow).copy(categoryId = old.id))
        fx.categories.disable(old.id)
        val m = opened(rule.id)

        val view = m.view()

        assertEquals("此規則在啟用此分類或改選其他分類前不產生紀錄；不更改此欄位也可儲存，規則仍無法產生紀錄", view.categoryHint)
        assertEquals(listOf("舊分類（已停用）"), labels(view.categoryOptions).filter { it.startsWith("舊分類") })
        assertNull(view.accountHint)
        assertNull(view.toAccountHint)
    }

    @Test
    fun theViewShowsTheHintAndTheLinkWhenNoAccountIsActive() {
        fx.accounts.archive(fx.bank.id)
        fx.accounts.archive(fx.cash.id)

        val view = opened().view()

        assertEquals("尚無可用帳戶，請先新增帳戶。", view.noAccountsHint)
        assertEquals("前往新增帳戶", view.addAccountLinkLabel)
        assertNull(view.noCategoriesHint)
        assertFalse(view.accountFieldEnabled)
    }

    @Test
    fun theViewShowsTheHintAndTheLinkWhenNoCategoryIsEnabled() {
        fx.categories.disable(fx.food.id)

        val view = opened().view()

        assertEquals("尚無可用分類，請先新增分類。", view.noCategoriesHint)
        assertEquals("前往新增分類", view.addCategoryLinkLabel)
        assertNull(view.noAccountsHint)
        assertFalse(view.categoryFieldEnabled)
    }

    @Test
    fun theViewOfAFailedReadOfTheOptionsShowsTheErrorAndTheRetry() {
        val m = model()
        m.open()
        flakyAccounts.failReads = true
        m.finishOptionsRead(m.readOptions())

        val view = m.view()

        assertEquals("查詢失敗，請重新操作。", view.optionsError)
        assertEquals("重試", view.retryLabel)
        assertFalse(view.canSave)
    }
}
