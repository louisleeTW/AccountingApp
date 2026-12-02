package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.account.InMemoryAccountRepository
import com.accountingapp.domain.budget.BudgetKind
import com.accountingapp.domain.budget.BudgetRepository
import com.accountingapp.domain.budget.BudgetService
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.budget.InMemoryBudgetRepository
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.category.Category
import com.accountingapp.domain.category.CategoryService
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.category.InMemoryCategoryRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.store.InMemoryStoreRepository
import com.accountingapp.domain.transaction.InMemoryTransactionRepository
import com.accountingapp.domain.transaction.TransactionRepository
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionService
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A budget repository that can be told to fail, to test the failure scenarios. */
private class FlakyBudgetRepository(private val inner: BudgetRepository) : BudgetRepository {
    var failReads = false
    var failWrites = false

    override fun settingsOf(target: BudgetTarget): Map<YearMonth, BudgetSetting> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.settingsOf(target)
    }

    override fun settingsOfAll(kind: BudgetKind): Map<String, Map<YearMonth, BudgetSetting>> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.settingsOfAll(kind)
    }

    override fun save(target: BudgetTarget, month: YearMonth, setting: BudgetSetting) {
        if (failWrites) throw IllegalStateException("write failed")
        inner.save(target, month, setting)
    }
}

/** An account repository whose reads by id can be told to fail after a number of working reads. */
private class FlakyAccountRepository(private val inner: AccountRepository) : AccountRepository {
    /** How many reads by id still work; null for no failure. */
    var readsBeforeFailure: Int? = null

    override fun get(id: String): Account? {
        val left = readsBeforeFailure
        if (left != null) {
            if (left <= 0) throw IllegalStateException("read failed")
            readsBeforeFailure = left - 1
        }
        return inner.get(id)
    }

    override fun getAll(): List<Account> = inner.getAll()

    override fun save(account: Account) = inner.save(account)
}

/** Counts how often all records are read. */
private class CountingTransactionRepository(private val inner: TransactionRepository) : TransactionRepository by inner {
    var getAllCalls = 0

    override fun getAll() = inner.getAll().also { getAllCalls++ }
}

class BudgetPageModelTest {
    private val accountRepo = FlakyAccountRepository(InMemoryAccountRepository())
    private val categoryRepo = InMemoryCategoryRepository()
    private val transactionRepo = InMemoryTransactionRepository()
    private val budgetRepo = FlakyBudgetRepository(InMemoryBudgetRepository())
    private val accounts = AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository())
    private val categories = CategoryService(categoryRepo)
    private val transactions = TransactionService(transactionRepo, accountRepo, categoryRepo, stores = InMemoryStoreRepository())
    private val budgets = BudgetService(budgetRepo, accounts, categories, transactionRepo)
    private var today = CalendarDate(2026, 11, 21)
    private val model by lazy { BudgetPageModel(budgets, today = { today }) }

    private val nov = YearMonth(2026, 11)

    private fun expense(date: CalendarDate, amount: Long, account: Account, category: Category) =
        transactions.add(TransactionDraft(TransactionType.EXPENSE, date, amount, account.id, categoryId = category.id))

    /** The data of the calculation example of the specification, for 2026/11. */
    private class Example(val cash: Account, val bank: Account, val oldCard: Account, val food: Category, val traffic: Category)

    private fun calculationExample(): Example {
        val cash = accounts.create("現金", AccountType.CASH, 0)
        val bank = accounts.create("銀行", AccountType.CURRENT, 0)
        val oldCard = accounts.create("舊卡", AccountType.CURRENT, 0)
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        val traffic = categories.add(CategoryType.EXPENSE, "交通")
        val salary = categories.add(CategoryType.INCOME, "薪資")
        expense(CalendarDate(2026, 11, 3), 1_200, cash, food)
        expense(CalendarDate(2026, 11, 10), 2_000, bank, food)
        expense(CalendarDate(2026, 11, 12), 500, oldCard, food)
        expense(CalendarDate(2026, 11, 15), 300, cash, traffic)
        transactions.add(TransactionDraft(TransactionType.INCOME, CalendarDate(2026, 11, 20), 50_000, cash.id, categoryId = salary.id))
        transactions.add(TransactionDraft(TransactionType.TRANSFER, CalendarDate(2026, 11, 22), 1_000, cash.id, toAccountId = bank.id))
        expense(CalendarDate(2026, 11, 28), 3_600, cash, food)
        expense(CalendarDate(2026, 12, 1), 800, cash, food)
        accounts.archive(oldCard.id)
        budgets.setAmount(BudgetTarget.account(cash.id), nov, 5_000)
        budgets.setAmount(BudgetTarget.category(food.id), nov, 8_000)
        return Example(cash, bank, oldCard, food, traffic)
    }

    private fun BudgetRowItem.texts() = listOf(name, budgetText, usedText, remainingText)

    // 載入與顯示

    @Test
    fun enteringThePageShowsLoadingForTheCurrentMonth() {
        val state = model.state

        assertTrue(state.loading)
        assertEquals(YearMonth(2026, 11), state.month)
        assertEquals("2026/11", state.monthText)
        assertTrue(state.accounts.isEmpty())
        assertTrue(state.categories.isEmpty())
        assertNull(state.message)
    }

    @Test
    fun calculationExampleIsShownWithThousandsSeparatorsUnlimitedOverspentAndDash() {
        calculationExample()

        val state = model.load()

        assertFalse(state.loading)
        assertEquals(
            listOf(listOf("現金", "5,000", "5,100", "超支 100"), listOf("銀行", "不設限", "2,000", "-")),
            state.accounts.map { it.texts() },
        )
        assertEquals(
            listOf(listOf("餐飲", "8,000", "7,300", "700"), listOf("交通", "不設限", "300", "-")),
            state.categories.map { it.texts() },
        )
        assertEquals(listOf(true, false), state.accounts.map { it.overspent })
        assertEquals(listOf(false, false), state.categories.map { it.overspent })
        assertNull(state.accountsEmptyText)
        assertNull(state.categoriesEmptyText)
        assertNull(state.message)
    }

    @Test
    fun progressIsTheUsedShareOfTheBudgetCappedAtFullAndAbsentWithoutLimit() {
        calculationExample()
        val unused = accounts.create("郵局", AccountType.CURRENT, 0)
        budgets.setAmount(BudgetTarget.account(unused.id), nov, 1_000)

        val state = model.load()

        // 現金 5,100 of 5,000 is over the budget: the bar is full. 銀行 has no limit: no bar.
        assertEquals(1f, state.accounts.first { it.name == "現金" }.progress)
        assertNull(state.accounts.first { it.name == "銀行" }.progress)
        // 郵局 has a budget and no expense: an empty bar.
        assertEquals(0f, state.accounts.first { it.name == "郵局" }.progress)
        // 餐飲 7,300 of 8,000.
        assertEquals(7_300f / 8_000f, state.categories.first { it.name == "餐飲" }.progress)
        assertNull(state.categories.first { it.name == "交通" }.progress)
    }

    @Test
    fun rowWithoutExpenseShowsUsedZero() {
        accounts.create("現金", AccountType.CASH, 0)
        categories.add(CategoryType.EXPENSE, "餐飲")

        val state = model.load()

        assertEquals(listOf("現金", "不設限", "0", "-"), state.accounts.single().texts())
        assertEquals(listOf("餐飲", "不設限", "0", "-"), state.categories.single().texts())
    }

    @Test
    fun budgetEqualToUsedShowsRemainingZeroWithoutWarning() {
        val cash = accounts.create("現金", AccountType.CASH, 0)
        val food = categories.add(CategoryType.EXPENSE, "餐飲")
        expense(CalendarDate(2026, 11, 3), 1_000, cash, food)
        budgets.setAmount(BudgetTarget.account(cash.id), nov, 1_000)

        val row = model.load().accounts.single()

        assertEquals("0", row.remainingText)
        assertFalse(row.overspent)
    }

    @Test
    fun noActiveAccountShowsNoDataInTheAccountAreaOnly() {
        categories.add(CategoryType.EXPENSE, "餐飲")
        accounts.archive(accounts.create("舊卡", AccountType.CASH, 0).id)

        val state = model.load()

        assertTrue(state.accounts.isEmpty())
        assertEquals("查無資料", state.accountsEmptyText)
        assertEquals(1, state.categories.size)
        assertNull(state.categoriesEmptyText)
        assertNull(state.message)
    }

    @Test
    fun noEnabledExpenseCategoryShowsNoDataInTheCategoryAreaOnly() {
        accounts.create("現金", AccountType.CASH, 0)
        categories.add(CategoryType.INCOME, "薪資")
        categories.disable(categories.add(CategoryType.EXPENSE, "餐飲").id)

        val state = model.load()

        assertEquals(1, state.accounts.size)
        assertNull(state.accountsEmptyText)
        assertTrue(state.categories.isEmpty())
        assertEquals("查無資料", state.categoriesEmptyText)
    }

    // 切換月份

    @Test
    fun switchingMonthShowsLoadingForTheNewMonthThenItsContent() {
        val example = calculationExample()
        budgets.setAmount(BudgetTarget.account(example.cash.id), YearMonth(2026, 12), 100)
        model.load()

        val loading = model.nextMonth()
        val loaded = model.load()

        assertTrue(loading.loading)
        assertEquals("2026/12", loading.monthText)
        assertTrue(loading.accounts.isEmpty())
        assertEquals("2026/12", loaded.monthText)
        assertEquals(listOf("現金", "100", "800", "超支 700"), loaded.accounts.first().texts())
    }

    @Test
    fun switchingToThePreviousMonthShowsLoadingForThatMonthThenItsContent() {
        val example = calculationExample()
        budgets.setAmount(BudgetTarget.account(example.cash.id), YearMonth(2026, 10), 300)
        model.load()

        val loading = model.previousMonth()
        val loaded = model.load()

        assertTrue(loading.loading)
        assertEquals("2026/10", loading.monthText)
        assertTrue(loading.accounts.isEmpty())
        assertEquals("2026/10", loaded.monthText)
        assertEquals(listOf("現金", "300", "0", "300"), loaded.accounts.first().texts())
    }

    @Test
    fun monthsCanBeSwitchedAcrossYearsWithNoRange() {
        model.load()

        assertEquals("2025/12", repeatTimes(11) { model.previousMonth().monthText })
        assertEquals("2026/01", model.nextMonth().monthText)
        assertEquals("2027/01", repeatTimes(12) { model.nextMonth().monthText })
    }

    private fun repeatTimes(count: Int, step: () -> String): String {
        var last = ""
        repeat(count) { last = step() }
        return last
    }

    @Test
    fun currentMonthFollowsTheDeviceDate() {
        today = CalendarDate(2027, 1, 31)

        assertEquals("2027/01", model.state.monthText)
    }

    // 查詢失敗

    @Test
    fun failureAfterAnEarlierSuccessKeepsTheEarlierContentAndGoesBackToTheEarlierMonth() {
        calculationExample()
        val earlier = model.load()
        budgetRepo.failReads = true
        model.nextMonth()

        val state = model.load()

        assertFalse(state.loading)
        assertEquals("2026/11", state.monthText)
        assertEquals(earlier.accounts, state.accounts)
        assertEquals(earlier.categories, state.categories)
        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun monthCanBeSwitchedAgainToRetryAfterAFailure() {
        calculationExample()
        model.load()
        budgetRepo.failReads = true
        model.nextMonth()
        model.load()
        budgetRepo.failReads = false

        model.nextMonth()
        val state = model.load()

        assertEquals("2026/12", state.monthText)
        assertNull(state.message)
    }

    @Test
    fun failureOnTheFirstLoadShowsNoRowsKeepsTheCurrentMonthAndSaysNoEmptyText() {
        calculationExample()
        budgetRepo.failReads = true

        val state = model.load()

        assertFalse(state.loading)
        assertEquals("2026/11", state.monthText)
        assertTrue(state.accounts.isEmpty())
        assertTrue(state.categories.isEmpty())
        assertNull(state.accountsEmptyText)
        assertNull(state.categoriesEmptyText)
        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun firstLoadFailureKeepsTheCurrentMonthAfterSwitchingAndAllowsRetry() {
        calculationExample()
        budgetRepo.failReads = true
        model.load()
        model.nextMonth()

        val failed = model.load()
        budgetRepo.failReads = false
        model.nextMonth()
        val retried = model.load()

        assertEquals("2026/11", failed.monthText)
        assertEquals("2026/12", retried.monthText)
        assertEquals(2, retried.accounts.size)
        assertNull(retried.message)
    }

    @Test
    fun enteringThePageAgainStartsFromTheCurrentMonthWithoutEarlierContent() {
        calculationExample()
        model.load()
        model.nextMonth()
        model.load()

        val state = model.open()

        assertTrue(state.loading)
        assertEquals("2026/11", state.monthText)
        assertTrue(state.accounts.isEmpty())
    }

    @Test
    fun enteringThePageAgainUsesTheDeviceDateOfThatMoment() {
        calculationExample()
        model.load()
        today = CalendarDate(2026, 12, 1)

        val state = model.open()

        assertTrue(state.loading)
        assertEquals("2026/12", state.monthText)
        assertEquals("2026/12", model.load().monthText)
    }

    @Test
    fun failureOnTheFirstLoadAfterEnteringAgainShowsNoRowsAndTheCurrentMonth() {
        calculationExample()
        model.load()
        model.nextMonth()
        model.load()
        model.open()
        budgetRepo.failReads = true

        val state = model.load()

        assertFalse(state.loading)
        assertEquals("2026/11", state.monthText)
        assertTrue(state.accounts.isEmpty())
        assertTrue(state.categories.isEmpty())
        assertNull(state.accountsEmptyText)
        assertNull(state.categoriesEmptyText)
        assertEquals(ActionOutcome.Failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun loadingThePageReadsAllRecordsOnce() {
        calculationExample()
        val counting = CountingTransactionRepository(transactionRepo)
        val countingModel = BudgetPageModel(BudgetService(budgetRepo, accounts, categories, counting), today = { today })

        countingModel.load()

        assertEquals(1, counting.getAllCalls)
    }

    // 點擊資料列

    @Test
    fun tappingAnActiveAccountRowOpensTheDialogForThatAccountAndMonth() {
        val example = calculationExample()
        model.load()

        val result = assertIs<BudgetTapResult.OpenDialog>(model.tapAccount(example.cash.id))

        assertEquals("設定預算", result.dialog.title)
        assertEquals("現金（2026/11）", result.dialog.subjectText)
        assertEquals("5000", result.dialog.amountText)
        assertEquals("此變更也會套用到之後沒有自己金額的月份", result.dialog.scopeNote)
        assertEquals(BudgetTarget.account(example.cash.id), result.dialog.target)
        assertEquals(nov, result.dialog.month)
        assertFalse(model.state.loading)
    }

    @Test
    fun fieldOfAnUnlimitedTargetIsEmptyButDisplaysTheDashFromTheStartAndOtherFieldsHoldTheirAmount() {
        val example = calculationExample()
        model.load()

        val withBudget = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(example.food.id)).dialog
        val withBudgetState = assertNotNull(model.dialogState)
        val unlimited = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(example.traffic.id)).dialog
        val unlimitedState = assertNotNull(model.dialogState)

        assertEquals("8000", withBudgetState.text)
        assertEquals("8000", withBudgetState.displayText)
        assertNull(withBudgetState.emptyDisplay)
        assertEquals(withBudget, withBudgetState.dialog)
        assertTrue(withBudgetState.canSave)
        // The dash is only what the field displays; the typed text is empty.
        assertEquals("", unlimitedState.text)
        assertEquals("-", unlimitedState.displayText)
        assertEquals("-", unlimitedState.emptyDisplay)
        assertEquals(unlimited, unlimitedState.dialog)
        assertFalse(unlimitedState.saving)
        // Save is disabled, and the untouched dash shows no red box.
        assertFalse(unlimitedState.canSave)
        assertNull(unlimitedState.error)
        assertEquals("請輸入預算金額", unlimitedState.placeholder)
    }

    @Test
    fun typingOverTheDisplayedDashReplacesItAndClearingTheFieldShowsThePromptWithoutTheDash() {
        val example = calculationExample()
        model.load()
        model.tapCategory(example.traffic.id)

        val typed = assertNotNull(model.editAmount("5"))
        val more = assertNotNull(model.editAmount("500"))
        val cleared = assertNotNull(model.editAmount(""))
        val again = assertNotNull(model.editAmount("7"))

        assertEquals("5", typed.text)
        assertEquals("5", typed.displayText)
        assertNull(typed.emptyDisplay)
        assertTrue(typed.canSave)
        assertEquals("500", more.text)
        assertEquals("", cleared.text)
        assertEquals("", cleared.displayText)
        assertNull(cleared.emptyDisplay)
        assertFalse(cleared.canSave)
        assertNull(cleared.error)
        assertEquals("7", again.text)
    }

    @Test
    fun aDashTheUserTypesIsAnInvalidAmountWithTheRedBoxOnAnUnlimitedTargetAndOnATargetWithABudget() {
        val example = calculationExample()
        model.load()
        model.tapCategory(example.traffic.id)

        val onUnlimited = assertNotNull(model.editAmount("-"))
        model.cancelDialog()
        model.tapAccount(example.cash.id)
        val onBudgeted = assertNotNull(model.editAmount("-"))

        assertEquals("-", onUnlimited.text)
        assertEquals("預算金額須為 1 至 999,999,999 的整數。", onUnlimited.error)
        assertFalse(onUnlimited.canSave)
        assertEquals("-", onUnlimited.displayText)
        assertNull(onUnlimited.emptyDisplay)
        assertEquals("預算金額須為 1 至 999,999,999 的整數。", onBudgeted.error)
        assertFalse(onBudgeted.canSave)
    }

    @Test
    fun aMinusBeforeDigitsTypedOnAnUnlimitedTargetIsInvalid() {
        val example = calculationExample()
        model.load()
        model.tapCategory(example.traffic.id)

        val state = assertNotNull(model.editAmount("-5"))

        assertEquals("-5", state.text)
        assertEquals("預算金額須為 1 至 999,999,999 的整數。", state.error)
        assertFalse(state.canSave)
    }

    @Test
    fun anInvalidTypedAmountShowsTheMessageInTheDialogStateAndDisablesSave() {
        val example = calculationExample()
        model.load()
        model.tapAccount(example.cash.id)

        val state = assertNotNull(model.editAmount("0"))

        assertEquals("預算金額須為 1 至 999,999,999 的整數。", state.error)
        assertFalse(state.canSave)
    }

    @Test
    fun theDashAloneIsAnInvalidAmountForTheAmountRule() {
        assertEquals(BudgetAmountInput.Invalid, parseBudgetAmount("-"))
        assertEquals("預算金額須為 1 至 999,999,999 的整數。", budgetAmountError("-"))
        assertFalse(canSaveBudget("-"))
    }

    @Test
    fun editingWithoutAnOpenDialogDoesNothing() {
        assertNull(model.dialogState)
        assertNull(model.editAmount("5"))
        assertFalse(model.beginSave())
    }

    @Test
    fun theQueryAndSaveFailureMessagesAreTheSpecifiedTexts() {
        assertEquals("查詢失敗，請重新操作。", BudgetPageModel.QUERY_FAILURE)
        assertEquals("設定失敗，請重新操作。", BudgetPageModel.SAVE_FAILURE)
    }

    @Test
    fun stoppingTheLoadingOfAPageStateKeepsItsContent() {
        val example = calculationExample()
        val loaded = model.load()
        val stuck = loaded.copy(loading = true)

        val stopped = stuck.stopLoading()

        assertFalse(stopped.loading)
        assertEquals(loaded.accounts, stopped.accounts)
        assertEquals(loaded.categories, stopped.categories)
        assertEquals(loaded.month, stopped.month)
    }

    @Test
    fun tappingAnEnabledCategoryRowOpensTheDialogWithTheEffectiveAmountOrNothingWhenUnlimited() {
        val example = calculationExample()
        model.load()

        val withBudget = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(example.food.id))
        val unlimited = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(example.traffic.id))

        assertEquals("餐飲（2026/11）", withBudget.dialog.subjectText)
        assertEquals("8000", withBudget.dialog.amountText)
        assertEquals("", unlimited.dialog.amountText)
        assertEquals("-", unlimited.dialog.defaultText)
        assertEquals("8,000", withBudget.dialog.defaultText)
    }

    @Test
    fun dialogOfAMonthWithoutOwnAmountStartsWithTheAmountThatIsInEffect() {
        val example = calculationExample()
        model.load()
        model.nextMonth()
        model.load()

        val result = assertIs<BudgetTapResult.OpenDialog>(model.tapAccount(example.cash.id))

        assertEquals("現金（2026/12）", result.dialog.subjectText)
        assertEquals("5000", result.dialog.amountText)
    }

    @Test
    fun dialogOpenedForAnAccountGivesTheSubjectTextAndTheDefaultAmountInEffect() {
        val example = calculationExample()
        model.load()

        val dialog = assertIs<BudgetTapResult.OpenDialog>(model.tapAccount(example.cash.id)).dialog

        assertEquals("現金（2026/11）", dialog.subjectText)
        assertEquals("5,000", dialog.defaultText)
        assertEquals("5000", dialog.amountText)
    }

    @Test
    fun closingTheDialogWithoutSavingLeavesTheStoredBudgetAndThePageUnchanged() {
        val example = calculationExample()
        model.load()
        val before = model.state
        assertIs<BudgetTapResult.OpenDialog>(model.tapAccount(example.cash.id))
        assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(example.food.id))

        // Cancel: the caller drops the dialog and calls no save function.
        assertEquals(before, model.state)
        assertFalse(model.state.loading)
        assertEquals(5_000L, budgets.effectiveBudget(BudgetTarget.account(example.cash.id), nov))
        assertEquals(8_000L, budgets.effectiveBudget(BudgetTarget.category(example.food.id), nov))
        assertEquals(before, model.load())
    }

    @Test
    fun tappingAnArchivedAccountRowFailsReloadsAndShowsTheMessageAfterTheReload() {
        val example = calculationExample()
        model.load()
        accounts.archive(example.cash.id)

        val result = model.tapAccount(example.cash.id)

        assertEquals(BudgetTapResult.Rejected("設定失敗，此帳戶(現金)已封存。"), result)
        assertTrue(model.state.loading)
        val reloaded = model.load()
        assertEquals(listOf("銀行"), reloaded.accounts.map { it.name })
        assertEquals(ActionOutcome.Failure("設定失敗，此帳戶(現金)已封存。"), reloaded.message)
    }

    @Test
    fun tappingADisabledCategoryRowFailsReloadsAndShowsTheMessageAfterTheReload() {
        val example = calculationExample()
        model.load()
        categories.disable(example.food.id)

        val result = model.tapCategory(example.food.id)

        assertEquals(BudgetTapResult.Rejected("設定失敗，此分類(餐飲)已停用。"), result)
        val reloaded = model.load()
        assertEquals(listOf("交通"), reloaded.categories.map { it.name })
        assertEquals(ActionOutcome.Failure("設定失敗，此分類(餐飲)已停用。"), reloaded.message)
    }

    @Test
    fun tappingARowOfAMissingTargetFailsWithTheGeneralMessage() {
        calculationExample()
        model.load()

        assertEquals(BudgetTapResult.Rejected("設定失敗，請重新操作。"), model.tapAccount("account-404"))
        assertEquals(BudgetTapResult.Rejected("設定失敗，請重新操作。"), model.tapCategory("category-404"))
    }

    @Test
    fun tappingARowWhenTheReadFailsFailsWithTheGeneralMessageAndReloads() {
        val example = calculationExample()
        model.load()
        budgetRepo.failReads = true

        val result = model.tapAccount(example.cash.id)

        assertEquals(BudgetTapResult.Rejected("設定失敗，請重新操作。"), result)
        assertTrue(model.state.loading)
        budgetRepo.failReads = false
        val reloaded = model.load()
        assertEquals(2, reloaded.accounts.size)
        assertEquals(ActionOutcome.Failure("設定失敗，請重新操作。"), reloaded.message)
    }

    @Test
    fun tappingARowWhenTheAccountReadFailsFailsWithTheGeneralMessageAndReloads() {
        val example = calculationExample()
        model.load()
        accountRepo.readsBeforeFailure = 0

        val result = model.tapAccount(example.cash.id)

        assertEquals(BudgetTapResult.Rejected("設定失敗，請重新操作。"), result)
        assertTrue(model.state.loading)
        accountRepo.readsBeforeFailure = null
        val reloaded = model.load()
        assertEquals(2, reloaded.accounts.size)
        assertEquals(ActionOutcome.Failure("設定失敗，請重新操作。"), reloaded.message)
    }

    @Test
    fun tappingAnArchivedRowWhenTheNameCannotBeReadFailsWithTheGeneralMessageAndReloads() {
        val example = calculationExample()
        model.load()
        accounts.archive(example.cash.id)
        accountRepo.readsBeforeFailure = 1

        val result = model.tapAccount(example.cash.id)

        assertEquals(BudgetTapResult.Rejected("設定失敗，請重新操作。"), result)
        assertTrue(model.state.loading)
        accountRepo.readsBeforeFailure = null
        val reloaded = model.load()
        assertEquals(listOf("銀行"), reloaded.accounts.map { it.name })
        assertEquals(ActionOutcome.Failure("設定失敗，請重新操作。"), reloaded.message)
    }

    // 設定預算 Dialog

    @Test
    fun amountTextIsRequiredAndMustBeAnIntegerFrom1To999999999() {
        assertEquals(BudgetAmountInput.Empty, parseBudgetAmount(""))
        assertEquals(BudgetAmountInput.Empty, parseBudgetAmount("   "))
        assertEquals(BudgetAmountInput.Valid(1), parseBudgetAmount("1"))
        assertEquals(BudgetAmountInput.Valid(5_000), parseBudgetAmount(" 5000 "))
        assertEquals(BudgetAmountInput.Valid(999_999_999), parseBudgetAmount("999999999"))
        listOf("0", "-1", "1000000000", "1.5", "abc", "1,000", "99999999999999999999", "+5").forEach {
            assertEquals(BudgetAmountInput.Invalid, parseBudgetAmount(it), it)
        }
    }

    @Test
    fun invalidAmountShowsTheMessageAndEmptyOrInvalidAmountDisablesSaveWithoutMessageWhenEmpty() {
        assertNull(budgetAmountError(""))
        assertFalse(canSaveBudget(""))
        assertEquals("預算金額須為 1 至 999,999,999 的整數。", budgetAmountError("0"))
        assertEquals("預算金額須為 1 至 999,999,999 的整數。", budgetAmountError("1000000000"))
        assertFalse(canSaveBudget("0"))
        assertNull(budgetAmountError("1"))
        assertTrue(canSaveBudget("1"))
        assertTrue(canSaveBudget("999999999"))
    }

    private fun openAccountDialog(id: String): BudgetDialog {
        model.load()
        return assertIs<BudgetTapResult.OpenDialog>(model.tapAccount(id)).dialog
    }

    @Test
    fun savingAnAmountClosesTheDialogReloadsAndShowsTheSuccessMessage() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.bank.id)

        val result = model.saveAmount(dialog, "1500")

        assertEquals(BudgetSaveResult.Closed(ActionOutcome.Success("設定成功，此對象(銀行)的預算已更新。")), result)
        assertTrue(model.state.loading)
        val reloaded = model.load()
        assertEquals(listOf("銀行", "1,500", "2,000", "超支 500"), reloaded.accounts[1].texts())
        assertEquals(ActionOutcome.Success("設定成功，此對象(銀行)的預算已更新。"), reloaded.message)
    }

    @Test
    fun messagesNameTheCurrentNameWhenTheTargetIsRenamedWhileTheDialogIsOpen() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.bank.id)
        accounts.update(example.bank.id, "活存", 0)

        val result = model.saveAmount(dialog, "1500")

        assertEquals(BudgetSaveResult.Closed(ActionOutcome.Success("設定成功，此對象(活存)的預算已更新。")), result)
        assertEquals("活存", model.load().accounts.first { it.id == example.bank.id }.name)
    }

    @Test
    fun savedAmountIsReportedAsSuccessWhenTheNameCannotBeReadAfterTheWrite() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.bank.id)
        accountRepo.readsBeforeFailure = 1

        val result = model.saveAmount(dialog, "1500")

        assertEquals(BudgetSaveResult.Closed(ActionOutcome.Success("設定成功，此對象(銀行)的預算已更新。")), result)
        assertTrue(model.state.loading)
        accountRepo.readsBeforeFailure = null
        assertEquals(1_500L, budgets.effectiveBudget(BudgetTarget.account(example.bank.id), nov))
    }

    @Test
    fun savingAnArchivedAccountWhenTheNameCannotBeReadKeepsTheDialogOpenWithTheGeneralMessage() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.cash.id)
        accounts.archive(example.cash.id)
        accountRepo.readsBeforeFailure = 1

        val result = model.saveAmount(dialog, "1500")

        assertEquals(BudgetSaveResult.StayOpen("設定失敗，請重新操作。"), result)
        assertFalse(model.state.loading)
    }

    @Test
    fun settingNoLimitClosesTheDialogReloadsAndShowsTheSuccessMessage() {
        val example = calculationExample()
        model.load()
        val dialog = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(example.food.id)).dialog

        val result = model.saveUnlimited(dialog)

        assertEquals(BudgetSaveResult.Closed(ActionOutcome.Success("設定成功，此對象(餐飲)的預算已更新。")), result)
        val reloaded = model.load()
        assertEquals(listOf("餐飲", "不設限", "7,300", "-"), reloaded.categories[0].texts())
        assertEquals(ActionOutcome.Success("設定成功，此對象(餐飲)的預算已更新。"), reloaded.message)
    }

    @Test
    fun budgetSavedForOneMonthAppliesToLaterMonthsWithoutOwnAmount() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.bank.id)
        model.saveAmount(dialog, "700")
        model.load()

        model.nextMonth()
        val later = model.load()

        assertEquals("700", later.accounts[1].budgetText)
    }

    @Test
    fun savingAndRejectingInASwitchedMonthUseTheSelectedMonth() {
        val example = calculationExample()
        model.load()
        model.nextMonth()
        model.load()
        val dialog = assertIs<BudgetTapResult.OpenDialog>(model.tapAccount(example.bank.id)).dialog

        val result = model.saveAmount(dialog, "700")

        assertEquals(YearMonth(2026, 12), dialog.month)
        assertEquals(BudgetSaveResult.Closed(ActionOutcome.Success("設定成功，此對象(銀行)的預算已更新。")), result)
        assertEquals("2026/12", model.state.monthText)
        assertEquals(listOf("銀行", "700", "0", "700"), model.load().accounts[1].texts())
        assertNull(budgets.effectiveBudget(BudgetTarget.account(example.bank.id), nov))
        accounts.archive(example.cash.id)
        assertIs<BudgetTapResult.Rejected>(model.tapAccount(example.cash.id))
        assertEquals("2026/12", model.state.monthText)
    }

    @Test
    fun savingAnArchivedAccountClosesTheDialogReloadsAndShowsTheArchivedMessage() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.cash.id)
        accounts.archive(example.cash.id)

        val result = model.saveAmount(dialog, "100")

        assertEquals(BudgetSaveResult.Closed(ActionOutcome.Failure("設定失敗，此帳戶(現金)已封存。")), result)
        val reloaded = model.load()
        assertEquals(listOf("銀行"), reloaded.accounts.map { it.name })
        assertEquals(ActionOutcome.Failure("設定失敗，此帳戶(現金)已封存。"), reloaded.message)
        accounts.unarchive(example.cash.id)
        model.open()
        assertEquals("5,000", model.load().accounts[0].budgetText)
    }

    @Test
    fun settingNoLimitOnADisabledCategoryClosesTheDialogReloadsAndShowsTheDisabledMessage() {
        val example = calculationExample()
        model.load()
        val dialog = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(example.food.id)).dialog
        categories.disable(example.food.id)

        val result = model.saveUnlimited(dialog)

        assertEquals(BudgetSaveResult.Closed(ActionOutcome.Failure("設定失敗，此分類(餐飲)已停用。")), result)
        assertEquals(ActionOutcome.Failure("設定失敗，此分類(餐飲)已停用。"), model.load().message)
    }

    @Test
    fun writeFailureKeepsTheDialogOpenWithTheInputAndDoesNotReload() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.bank.id)
        budgetRepo.failWrites = true

        val result = model.saveAmount(dialog, "1500")

        assertEquals(BudgetSaveResult.StayOpen("設定失敗，請重新操作。"), result)
        assertFalse(model.state.loading)
        assertNull(model.state.message)
        assertNull(budgets.effectiveBudget(BudgetTarget.account(example.bank.id), nov))
        budgetRepo.failWrites = false
        assertIs<BudgetSaveResult.Closed>(model.saveAmount(dialog, "1500"))
        assertEquals(1_500L, budgets.effectiveBudget(BudgetTarget.account(example.bank.id), nov))
    }

    @Test
    fun writeFailureOfNoLimitAlsoKeepsTheDialogOpen() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.cash.id)
        budgetRepo.failWrites = true

        assertEquals(BudgetSaveResult.StayOpen("設定失敗，請重新操作。"), model.saveUnlimited(dialog))
        assertEquals("5,000", model.state.accounts[0].budgetText)
        budgetRepo.failWrites = false
        assertEquals(5_000L, budgets.effectiveBudget(BudgetTarget.account(example.cash.id), nov))
    }

    @Test
    fun disabledCheckComesBeforeTheWriteFailure() {
        val example = calculationExample()
        model.load()
        val dialog = assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(example.food.id)).dialog
        categories.disable(example.food.id)
        budgetRepo.failWrites = true

        val result = model.saveAmount(dialog, "100")

        assertEquals(BudgetSaveResult.Closed(ActionOutcome.Failure("設定失敗，此分類(餐飲)已停用。")), result)
        budgetRepo.failWrites = false
        categories.enable(example.food.id)
        assertEquals(8_000L, budgets.effectiveBudget(BudgetTarget.category(example.food.id), nov))
    }

    @Test
    fun archivedCheckComesBeforeTheWriteFailure() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.cash.id)
        accounts.archive(example.cash.id)
        budgetRepo.failWrites = true

        assertIs<BudgetSaveResult.Closed>(model.saveAmount(dialog, "100"))
    }

    @Test
    fun invalidAmountTextIsRejectedAsAFieldErrorAndNothingIsSaved() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.cash.id)

        val result = model.saveAmount(dialog, "0")

        assertEquals(BudgetSaveResult.FieldError("預算金額須為 1 至 999,999,999 的整數。"), result)
        assertFalse(model.state.loading)
        assertEquals(5_000L, budgets.effectiveBudget(BudgetTarget.account(example.cash.id), nov))
    }

    // 對話框狀態：儲存中、保留輸入、關閉

    private fun openCategoryDialog(id: String): BudgetDialog {
        model.load()
        return assertIs<BudgetTapResult.OpenDialog>(model.tapCategory(id)).dialog
    }

    @Test
    fun theDialogStateIsSavingFromTheClickUntilTheWriteEndsAndThenTheDialogCloses() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.cash.id)
        model.editAmount("6000")

        assertTrue(model.beginSave())
        val during = assertNotNull(model.dialogState)
        val result = model.saveAmount(dialog, "6000")

        assertTrue(during.saving)
        assertFalse(during.canSave)
        assertIs<BudgetSaveResult.Closed>(result)
        assertNull(model.dialogState)
        assertEquals(6_000L, budgets.effectiveBudget(BudgetTarget.account(example.cash.id), nov))
    }

    @Test
    fun theDialogDrawsSaveInNormalColoursButTakesNoTapWhileTheSaveRuns() {
        val example = calculationExample()
        model.load()
        model.tapAccount(example.cash.id)
        val blank = assertNotNull(model.editAmount(""))
        val typed = assertNotNull(model.editAmount("6000"))

        assertTrue(model.beginSave())
        val during = assertNotNull(model.dialogState)

        assertEquals(SaveButtonLook.DISABLED, blank.saveButton)
        assertEquals(SaveButtonLook.ENABLED, typed.saveButton)
        assertEquals(SaveButtonLook.SAVING, during.saveButton)
        assertFalse(during.saveButton.takesTap)
        assertFalse(during.saveButton.drawnDisabled)
    }

    @Test
    fun theDialogStateIsSavingFromTheNoLimitClickUntilTheWriteEnds() {
        val example = calculationExample()
        val dialog = openCategoryDialog(example.food.id)

        assertTrue(model.beginSave())
        assertTrue(assertNotNull(model.dialogState).saving)
        val result = model.saveUnlimited(dialog)

        assertIs<BudgetSaveResult.Closed>(result)
        assertNull(model.dialogState)
    }

    @Test
    fun aSecondClickWhileSavingIsIgnoredAndTheInputCannotBeEdited() {
        val example = calculationExample()
        openAccountDialog(example.cash.id)
        model.editAmount("6000")
        assertTrue(model.beginSave())

        assertFalse(model.beginSave())
        val edited = assertNotNull(model.editAmount("7000"))

        assertEquals("6000", edited.text)
        assertTrue(edited.saving)
    }

    @Test
    fun cancellingTheDialogClosesItAndLeavesTheBudgetsAndThePageUnchanged() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.cash.id)
        val before = model.state
        model.editAmount("1")

        model.cancelDialog()

        assertNull(model.dialogState)
        assertEquals(before, model.state)
        assertEquals(5_000L, budgets.effectiveBudget(dialog.target, nov))
    }

    @Test
    fun writeFailureOfSavingAndOfNoLimitEndsSavingKeepsTheInputAndTheStoredBudgetThenTheSameClickSucceeds() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.cash.id)
        model.editAmount("6000")
        budgetRepo.failWrites = true

        assertTrue(model.beginSave())
        val failedSave = model.saveAmount(dialog, "6000")
        val afterSave = assertNotNull(model.dialogState)
        assertTrue(model.beginSave())
        val failedNoLimit = model.saveUnlimited(dialog)
        val afterNoLimit = assertNotNull(model.dialogState)

        assertEquals(BudgetSaveResult.StayOpen("設定失敗，請重新操作。"), failedSave)
        assertEquals(BudgetSaveResult.StayOpen("設定失敗，請重新操作。"), failedNoLimit)
        listOf(afterSave, afterNoLimit).forEach {
            assertFalse(it.saving)
            assertEquals("6000", it.text)
            assertEquals(dialog, it.dialog)
            assertTrue(it.canSave)
        }
        assertEquals(5_000L, budgets.effectiveBudget(dialog.target, nov))

        budgetRepo.failWrites = false
        assertTrue(model.beginSave())
        val retried = model.saveAmount(dialog, "6000")

        val success = ActionOutcome.Success("設定成功，此對象(現金)的預算已更新。")
        assertEquals(BudgetSaveResult.Closed(success), retried)
        assertNull(model.dialogState)
        assertTrue(model.state.loading)
        val reloaded = model.load()
        assertEquals(success, reloaded.message)
        assertEquals("6,000", reloaded.accounts[0].budgetText)
    }

    @Test
    fun anAmountFieldErrorEndsSavingAndKeepsTheDialogOpen() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.cash.id)
        model.editAmount("0")
        assertTrue(model.beginSave())

        val result = model.saveAmount(dialog, "0")

        assertIs<BudgetSaveResult.FieldError>(result)
        val state = assertNotNull(model.dialogState)
        assertFalse(state.saving)
        assertEquals("0", state.text)
    }

    @Test
    fun anErrorOutsideTheModelEndsSavingKeepsTheInputAndGivesTheSaveFailure() {
        val example = calculationExample()
        openAccountDialog(example.cash.id)
        model.editAmount("6000")
        assertTrue(model.beginSave())

        val result = model.abortSave()

        assertEquals(BudgetSaveResult.StayOpen("設定失敗，請重新操作。"), result)
        val state = assertNotNull(model.dialogState)
        assertFalse(state.saving)
        assertEquals("6000", state.text)
    }

    @Test
    fun savingAnAccountArchivedAfterTheDialogOpenedClosesTheDialogEndsSavingReloadsAndKeepsTheBudget() {
        val example = calculationExample()
        val dialog = openAccountDialog(example.cash.id)
        model.editAmount("6000")
        accounts.archive(example.cash.id)

        assertTrue(model.beginSave())
        val result = model.saveAmount(dialog, "6000")

        val message = ActionOutcome.Failure("設定失敗，此帳戶(現金)已封存。")
        assertEquals(BudgetSaveResult.Closed(message), result)
        assertNull(model.dialogState)
        assertTrue(model.state.loading)
        val reloaded = model.load()
        assertEquals(message, reloaded.message)
        assertEquals(listOf("銀行"), reloaded.accounts.map { it.name })
        assertEquals(5_000L, budgets.effectiveBudget(BudgetTarget.account(example.cash.id), nov))
    }

    @Test
    fun settingNoLimitOnACategoryDisabledAfterTheDialogOpenedClosesTheDialogEndsSavingReloadsAndKeepsTheBudget() {
        val example = calculationExample()
        val dialog = openCategoryDialog(example.food.id)
        categories.disable(example.food.id)

        assertTrue(model.beginSave())
        val result = model.saveUnlimited(dialog)

        val message = ActionOutcome.Failure("設定失敗，此分類(餐飲)已停用。")
        assertEquals(BudgetSaveResult.Closed(message), result)
        assertNull(model.dialogState)
        assertTrue(model.state.loading)
        assertEquals(message, model.load().message)
        categories.enable(example.food.id)
        assertEquals(8_000L, budgets.effectiveBudget(BudgetTarget.category(example.food.id), nov))
    }

    @Test
    fun aRejectedTapOfAnArchivedAccountOpensNoDialogReloadsKeepsTheMonthAndTheStoredBudgets() {
        val example = calculationExample()
        model.load()
        model.nextMonth()
        model.load()
        accounts.archive(example.cash.id)

        val result = model.tapAccount(example.cash.id)

        assertEquals(BudgetTapResult.Rejected("設定失敗，此帳戶(現金)已封存。"), result)
        assertNull(model.dialogState)
        assertTrue(model.state.loading)
        assertEquals("2026/12", model.state.monthText)
        val reloaded = model.load()
        assertEquals("2026/12", reloaded.monthText)
        assertEquals(listOf("銀行"), reloaded.accounts.map { it.name })
        assertEquals(5_000L, budgets.effectiveBudget(BudgetTarget.account(example.cash.id), nov))
        assertNull(budgets.effectiveBudget(BudgetTarget.account(example.bank.id), nov))
        assertEquals(8_000L, budgets.effectiveBudget(BudgetTarget.category(example.food.id), nov))
    }

    @Test
    fun aRejectedTapOfADisabledCategoryOpensNoDialogReloadsKeepsTheMonthAndTheStoredBudgets() {
        val example = calculationExample()
        model.load()
        model.nextMonth()
        model.load()
        categories.disable(example.food.id)

        val result = model.tapCategory(example.food.id)

        assertEquals(BudgetTapResult.Rejected("設定失敗，此分類(餐飲)已停用。"), result)
        assertNull(model.dialogState)
        assertTrue(model.state.loading)
        assertEquals("2026/12", model.state.monthText)
        val reloaded = model.load()
        assertEquals("2026/12", reloaded.monthText)
        assertEquals(listOf("交通"), reloaded.categories.map { it.name })
        assertEquals(8_000L, budgets.effectiveBudget(BudgetTarget.category(example.food.id), nov))
        assertEquals(5_000L, budgets.effectiveBudget(BudgetTarget.account(example.cash.id), nov))
        assertNull(budgets.effectiveBudget(BudgetTarget.category(example.traffic.id), nov))
    }

    // 查詢失敗後重試

    @Test
    fun aSuccessfulSwitchAfterAFailedLoadSetsTheRowsAndTheMonthOfTheNewMonth() {
        val example = calculationExample()
        budgets.setAmount(BudgetTarget.account(example.cash.id), YearMonth(2026, 12), 100)
        model.load()
        budgetRepo.failReads = true
        model.nextMonth()
        val failed = model.load()
        budgetRepo.failReads = false

        model.nextMonth()
        val retried = model.load()

        assertEquals("2026/11", failed.monthText)
        assertEquals("2026/12", retried.monthText)
        assertNull(retried.message)
        assertEquals(listOf("現金", "100", "800", "超支 700"), retried.accounts[0].texts())
        assertEquals(listOf("銀行", "不設限", "0", "-"), retried.accounts[1].texts())
        assertEquals(listOf("餐飲", "8,000", "800", "7,200"), retried.categories[0].texts())
    }

    @Test
    fun afterTheFaultEndsTheCurrentMonthShowsItsRowsAfterSwitchingAwayAndBackAndAfterEnteringAgain() {
        calculationExample()
        budgetRepo.failReads = true
        val failed = model.load()
        model.nextMonth()
        val failedSwitch = model.load()
        budgetRepo.failReads = false

        model.nextMonth()
        model.load()
        model.previousMonth()
        val back = model.load()
        model.open()
        val entered = model.load()

        assertTrue(failed.accounts.isEmpty())
        assertTrue(failed.categories.isEmpty())
        assertNull(failed.accountsEmptyText)
        assertEquals("2026/11", failedSwitch.monthText)
        assertTrue(failedSwitch.accounts.isEmpty())
        listOf(back, entered).forEach {
            assertEquals("2026/11", it.monthText)
            assertNull(it.message)
            assertEquals(
                listOf(listOf("現金", "5,000", "5,100", "超支 100"), listOf("銀行", "不設限", "2,000", "-")),
                it.accounts.map { row -> row.texts() },
            )
            assertEquals(
                listOf(listOf("餐飲", "8,000", "7,300", "700"), listOf("交通", "不設限", "300", "-")),
                it.categories.map { row -> row.texts() },
            )
        }
    }
}
