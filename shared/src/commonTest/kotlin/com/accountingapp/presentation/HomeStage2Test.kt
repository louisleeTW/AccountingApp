package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountRepository
import com.accountingapp.domain.account.AccountService
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.budget.BudgetKind
import com.accountingapp.domain.budget.BudgetRepository
import com.accountingapp.domain.budget.BudgetSetting
import com.accountingapp.domain.budget.BudgetTarget
import com.accountingapp.domain.card.InMemoryCardRepository
import com.accountingapp.domain.points.InMemoryPointsRecordRepository
import com.accountingapp.domain.recurring.CatchUpResult
import com.accountingapp.domain.recurring.RecurringFixture
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionDraft
import com.accountingapp.domain.transaction.TransactionType
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A rule store whose reads can be told to fail with a given exception. */
private class ThrowingRuleRepository(private val inner: RecurringRuleRepository) : RecurringRuleRepository {
    var readFailure: Exception? = null
    var writeFailure: Exception? = null

    override fun get(id: String): RecurringRule? {
        readFailure?.let { throw it }
        return inner.get(id)
    }

    override fun getAll(): List<RecurringRule> {
        readFailure?.let { throw it }
        return inner.getAll()
    }

    override fun save(rule: RecurringRule) {
        writeFailure?.let { throw it }
        inner.save(rule)
    }

    override fun delete(id: String) {
        writeFailure?.let { throw it }
        inner.delete(id)
    }

    override fun saveAll(transactions: List<Transaction>, rules: List<RecurringRule>) = inner.saveAll(transactions, rules)
}

private class ThrowingBudgetRepository(private val inner: BudgetRepository) : BudgetRepository {
    var readFailure: Exception? = null
    var writeFailure: Exception? = null

    /** Runs after a save went through, so a test can break the next read (the name read after a save). */
    var afterSave: (() -> Unit)? = null

    override fun settingsOf(target: BudgetTarget): Map<YearMonth, BudgetSetting> {
        readFailure?.let { throw it }
        return inner.settingsOf(target)
    }

    override fun settingsOfAll(kind: BudgetKind): Map<String, Map<YearMonth, BudgetSetting>> {
        readFailure?.let { throw it }
        return inner.settingsOfAll(kind)
    }

    override fun save(target: BudgetTarget, month: YearMonth, setting: BudgetSetting) {
        writeFailure?.let { throw it }
        inner.save(target, month, setting)
        afterSave?.invoke()
    }
}

/** An account store whose reads can be told to fail with a given exception. */
private class ThrowingAccountRepository(private val inner: AccountRepository) : AccountRepository {
    var readFailure: Exception? = null

    override fun get(id: String): Account? {
        readFailure?.let { throw it }
        return inner.get(id)
    }

    override fun getAll(): List<Account> = inner.getAll()
    override fun save(account: Account) = inner.save(account)
}

/** Stage-2 home page logic (首頁總覽-首頁): the warning mark, the home body, and the catch-up coordinator. */
class HomeStage2Test {
    private val fx = RecurringFixture()
    private val home = HomeModel(AccountListModel(fx.accounts, fx.balances))

    private fun accountNamed(name: String) = home.load().accounts.first { it.name == name }

    private fun spend(accountId: String, amount: Long, date: CalendarDate = CalendarDate(2027, 2, 1)) {
        fx.transactions.add(TransactionDraft(TransactionType.EXPENSE, date, amount, accountId = accountId, categoryId = fx.food.id))
    }

    // 警示標記 (純資料 and 計算規則)

    @Test
    fun anAccountBelowItsMinimumBalanceShowsTheWarningMarkWithItsHint() {
        val low = fx.accounts.create("存款", AccountType.CURRENT, 1_500, minimumBalance = 1_000)
        spend(low.id, 800) // balance 700 < 1,000

        val row = accountNamed("存款")

        assertTrue(row.belowMinimum)
        assertEquals("餘額低於存款下限", row.warningHint)
    }

    @Test
    fun anAccountAtItsMinimumBalanceShowsNoMark() {
        val account = fx.accounts.create("存款", AccountType.CURRENT, 1_500, minimumBalance = 1_000)
        spend(account.id, 500) // balance 1,000 = minimum

        val row = accountNamed("存款")

        assertFalse(row.belowMinimum)
        assertNull(row.warningHint)
    }

    @Test
    fun anAccountAboveItsMinimumBalanceShowsNoMark() {
        fx.accounts.create("存款", AccountType.CURRENT, 5_000, minimumBalance = 1_000)

        assertFalse(accountNamed("存款").belowMinimum)
    }

    @Test
    fun anAccountWithoutAMinimumBalanceShowsNoMarkEvenWhenNegative() {
        val account = fx.accounts.create("現金帳", AccountType.CASH, 100)
        spend(account.id, 900) // balance -800, no minimum

        val row = accountNamed("現金帳")

        assertFalse(row.belowMinimum)
        assertNull(row.warningHint)
    }

    @Test
    fun theMarkStaysWhileTheBalanceStaysBelowAndGoesWhenItReachesTheMinimum() {
        val account = fx.accounts.create("存款", AccountType.CURRENT, 900, minimumBalance = 1_000)
        assertTrue(accountNamed("存款").belowMinimum)
        assertTrue(accountNamed("存款").belowMinimum)

        fx.transactions.add(TransactionDraft(TransactionType.INCOME, CalendarDate(2027, 2, 2), 100, accountId = account.id, categoryId = fx.salary.id))

        assertFalse(accountNamed("存款").belowMinimum)
    }

    @Test
    fun aRecordDatedInTheFutureCountsForTheMark() {
        val account = fx.accounts.create("存款", AccountType.CURRENT, 1_500, minimumBalance = 1_000)
        spend(account.id, 800, CalendarDate(2030, 1, 1))

        assertTrue(accountNamed("存款").belowMinimum)
    }

    @Test
    fun onlySomeAccountsGetTheMarkAndTotalAndOrderAreAsInStage1() {
        fx.accounts.create("B", AccountType.CURRENT, 500, minimumBalance = 1_000)
        fx.accounts.create("A", AccountType.CASH, 2_000, minimumBalance = 1_000)
        val state = home.load()

        // The order of the account management: by name (A, B, then the accounts of the fixture).
        assertEquals(listOf("A", "B", "活存", "現金"), state.accounts.map { it.name })
        assertEquals(listOf(false, true, false, false), state.accounts.map { it.belowMinimum })
        assertEquals("NT$ 14,500", state.totalText)
        assertEquals("NT$ 500", state.accounts[1].balanceText)
        assertEquals("活存", state.accounts[1].typeLabel)
        assertEquals("隨身現金", state.accounts[0].typeLabel)
    }

    @Test
    fun anArchivedAccountIsNotShownAndIsNotCounted() {
        val account = fx.accounts.create("舊戶", AccountType.CURRENT, 100, minimumBalance = 1_000)
        fx.accounts.archive(account.id)

        val state = home.load()

        assertTrue(state.accounts.none { it.name == "舊戶" })
        assertEquals("NT$ 12,000", state.totalText)
    }

    // 情境: 進入首頁 (what the account area shows)

    private val rows = listOf(HomeAccount("玉山", "活存", "NT$ 52,300"))
    private val loaded = HomeState("NT$ 52,300", rows)

    @Test
    fun enteringTheHomeShowsLoadingAndNoTotalBeforeTheFirstLoadEnds() {
        val view = homeView(null, loading = true, loadFailed = false, holdLoading = false)

        assertEquals(HomeBody.Loading, view.body)
        assertEquals("—", view.totalText)
    }

    @Test
    fun aLoadedHomeWithAccountsShowsTheTotalAndTheAccountList() {
        val view = homeView(loaded, loading = false, loadFailed = false, holdLoading = false)

        assertEquals("NT$ 52,300", view.totalText)
        assertEquals(HomeBody.Accounts(rows), view.body)
    }

    @Test
    fun aLoadedHomeWithoutAccountsShowsZeroAndTheEmptyMessageWithoutAList() {
        val view = homeView(HomeState("NT$ 0", emptyList()), loading = false, loadFailed = false, holdLoading = false)

        assertEquals("NT$ 0", view.totalText)
        assertEquals(HomeBody.Empty("尚無帳戶，請先新增帳戶"), view.body)
    }

    @Test
    fun aFirstLoadFailureShowsTheDashAndTheSkeletonRowsNotAnEmptyHome() {
        val view = homeView(null, loading = false, loadFailed = true, holdLoading = false)

        assertEquals(HomeBody.Unavailable, view.body)
        assertEquals("—", view.totalText)
    }

    @Test
    fun aLaterLoadFailureKeepsTheEarlierContent() {
        val view = homeView(loaded, loading = false, loadFailed = true, holdLoading = false)

        assertEquals(HomeBody.Accounts(rows), view.body)
        assertEquals("NT$ 52,300", view.totalText)
    }

    @Test
    fun aReloadKeepsTheEarlierContentWithoutLoading() {
        val view = homeView(loaded, loading = true, loadFailed = false, holdLoading = false)

        assertEquals(HomeBody.Accounts(rows), view.body)
    }

    @Test
    fun aRetryAfterAFailureShowsLoadingWhileThereIsNoEarlierContent() {
        val view = homeView(null, loading = true, loadFailed = true, holdLoading = false)

        assertEquals(HomeBody.Loading, view.body)
    }

    @Test
    fun theHomeStaysLoadingWhileTheCatchUpOfTheAppStartRunsEvenWithEarlierContent() {
        val view = homeView(loaded, loading = false, loadFailed = false, holdLoading = true)

        assertEquals(HomeBody.Loading, view.body)
        assertEquals("—", view.totalText)
    }

    @Test
    fun pullToRefreshStartsNothingWhileAReadRunsOrTheCatchUpHoldsTheHome() {
        assertTrue(acceptsHomeRefresh(loading = false, holdLoading = false))
        assertFalse(acceptsHomeRefresh(loading = true, holdLoading = false))
        assertFalse(acceptsHomeRefresh(loading = false, holdLoading = true))
    }

    // 補建週期紀錄 (coordinator)

    private val coordinator = CatchUpCoordinator()

    @Test
    fun theFirstRunIsTheAppStartAndHoldsTheHomeUntilItEnds() {
        assertEquals(CatchUpState(running = false, holdsHome = false), coordinator.state)

        assertTrue(coordinator.tryStart())

        assertEquals(CatchUpState(running = true, holdsHome = true), coordinator.state)
        coordinator.finish(CatchUpResult.Done(0))
        assertEquals(CatchUpState(running = false, holdsHome = false), coordinator.state)
    }

    @Test
    fun aReturnToTheForegroundRunsWithoutHoldingTheHome() {
        coordinator.tryStart()
        coordinator.finish(CatchUpResult.Done(0))

        assertTrue(coordinator.tryStart())

        assertEquals(CatchUpState(running = true, holdsHome = false), coordinator.state)
    }

    @Test
    fun aReturnToTheForegroundWhileARunIsGoingOnStartsNoSecondRun() {
        assertTrue(coordinator.tryStart())

        assertFalse(coordinator.tryStart())
        assertFalse(coordinator.tryStart())

        assertEquals(CatchUpState(running = true, holdsHome = true), coordinator.state)
    }

    @Test
    fun afterTheRunEndsTheNextReturnStartsANewRun() {
        coordinator.tryStart()
        assertFalse(coordinator.tryStart())
        coordinator.finish(CatchUpResult.Done(2))

        assertTrue(coordinator.tryStart())
    }

    @Test
    fun oneOrMoreGeneratedRecordsGiveTheSuccessMessageWithTheCountAndAReload() {
        coordinator.tryStart()

        val outcome = coordinator.finish(CatchUpResult.Done(4))

        assertEquals(CatchUpOutcome("已補建 4 筆週期紀錄。", isError = false, reload = true), outcome)
    }

    @Test
    fun oneGeneratedRecordGivesTheMessageWithOne() {
        coordinator.tryStart()

        assertEquals("已補建 1 筆週期紀錄。", coordinator.finish(CatchUpResult.Done(1)).message)
    }

    @Test
    fun nothingGeneratedGivesNoMessageAndNoReload() {
        coordinator.tryStart()

        val outcome = coordinator.finish(CatchUpResult.Done(0))

        assertEquals(CatchUpOutcome(null, isError = false, reload = false), outcome)
    }

    @Test
    fun aFailedWriteGivesTheFailureMessageNoReloadAndShowsTheHomeAgain() {
        coordinator.tryStart()
        assertTrue(coordinator.state.holdsHome)

        val outcome = coordinator.finish(CatchUpResult.Failed)

        assertEquals(
            CatchUpOutcome("補建週期紀錄失敗，將於下次開啟 App 或回到前景時重試。", isError = true, reload = false),
            outcome,
        )
        assertEquals(CatchUpState(running = false, holdsHome = false), coordinator.state)
    }

    @Test
    fun aRunThatTheServiceRefusedBecauseAnotherIsRunningGivesNoMessage() {
        coordinator.tryStart()

        val outcome = coordinator.finish(CatchUpResult.AlreadyRunning)

        assertEquals(CatchUpOutcome(null, isError = false, reload = false), outcome)
        assertEquals(CatchUpState(), coordinator.state)
    }

    @Test
    fun anErrorOutsideTheServiceGivesTheFailureMessageAndEndsTheRun() {
        coordinator.tryStart()

        val outcome = coordinator.failed(IllegalStateException("database cannot open"))

        assertEquals("補建週期紀錄失敗，將於下次開啟 App 或回到前景時重試。", outcome.message)
        assertTrue(outcome.isError)
        assertEquals(CatchUpState(), coordinator.state)
        assertTrue(coordinator.tryStart())
    }

    @Test
    fun aCancelledRunIsNoFailureAndEndsTheRunSoTheNextReturnCanStartOne() {
        coordinator.tryStart()

        assertFailsWith<CancellationException> { coordinator.failed(CancellationException("activity left")) }

        assertEquals(CatchUpState(), coordinator.state)
        assertTrue(coordinator.tryStart())
    }

    // Acceptance example: a daily rule started three days ago and not processed yet, cold start.

    @Test
    fun aDailyRuleStartedThreeDaysAgoGivesFourRecordsTheMessageAndTheBalancesWithThem() {
        fx.today = CalendarDate(2027, 2, 16)
        fx.recurring.create(fx.expense(RecurringPeriod.DAILY, CalendarDate(2027, 2, 17), amount = 100), fx.today)
        fx.today = CalendarDate(2027, 2, 20) // cold start on the 20th
        assertEquals("NT$ 12,000", home.load().totalText)

        assertTrue(coordinator.tryStart())
        val outcome = coordinator.finish(fx.recurring.catchUp(fx.today))

        assertEquals("已補建 4 筆週期紀錄。", outcome.message)
        assertTrue(outcome.reload)
        val state = home.load()
        assertEquals("NT$ 11,600", state.totalText)
        assertEquals("NT$ 9,600", state.accounts.first { it.name == "活存" }.balanceText)
        assertEquals(4, fx.records().size)
    }

    @Test
    fun theCatchUpCanTakeAnAccountBelowItsMinimumAndTheMarkShowsAfterTheReload() {
        val low = fx.accounts.create("存款", AccountType.CURRENT, 1_000, minimumBalance = 900)
        fx.today = CalendarDate(2027, 2, 16)
        fx.recurring.create(
            com.accountingapp.domain.recurring.RecurringRuleDraft(
                TransactionType.EXPENSE, 60, low.id, null, fx.food.id, RecurringPeriod.DAILY, CalendarDate(2027, 2, 17), "",
            ),
            fx.today,
        )
        assertFalse(accountNamed("存款").belowMinimum)
        fx.today = CalendarDate(2027, 2, 20)

        coordinator.tryStart()
        coordinator.finish(fx.recurring.catchUp(fx.today))

        assertTrue(accountNamed("存款").belowMinimum) // 1,000 - 4 x 60 = 760 < 900
    }

    @Test
    fun aSecondCatchUpOfTheSameDayGeneratesNothingAndShowsNoMessage() {
        fx.today = CalendarDate(2027, 2, 16)
        fx.recurring.create(fx.expense(RecurringPeriod.DAILY, CalendarDate(2027, 2, 17)), fx.today)
        fx.today = CalendarDate(2027, 2, 20)
        coordinator.tryStart()
        coordinator.finish(fx.recurring.catchUp(fx.today))

        coordinator.tryStart()
        val outcome = coordinator.finish(fx.recurring.catchUp(fx.today))

        assertNull(outcome.message)
        assertFalse(outcome.reload)
        assertEquals(4, fx.records().size)
    }

    @Test
    fun aFailedWriteOfTheRunSavesNothingAndTheFailureMessageShows() {
        fx.today = CalendarDate(2027, 2, 16)
        fx.recurring.create(fx.expense(RecurringPeriod.DAILY, CalendarDate(2027, 2, 17)), fx.today)
        fx.today = CalendarDate(2027, 2, 20)
        fx.transactionRepo.failOnSave = true
        coordinator.tryStart()

        val outcome = coordinator.finish(fx.recurring.catchUp(fx.today))

        assertEquals(CatchUpCoordinator.FAILURE_MESSAGE, outcome.message)
        assertTrue(outcome.isError)
        assertEquals(0, fx.records().size)
        assertEquals("NT$ 12,000", home.load().totalText)
    }

    // A cancelled coroutine is no failure in a catch around a load or a save.

    @Test
    fun aCancelledReadOfTheRecurringListIsThrownAgainNotShownAsAQueryFailure() {
        val rules = ThrowingRuleRepository(fx.ruleRepo)
        val service = com.accountingapp.domain.recurring.RecurringService(rules, fx.transactions, fx.accountRepo, fx.categoryRepo)
        val model = RecurringListModel(service, fx.accounts, fx.categories, today = { fx.today })
        model.open()
        rules.readFailure = CancellationException("left the screen")

        assertFailsWith<CancellationException> { model.load() }
    }

    @Test
    fun aCancelledReadWhileTheRecurringEditTapIsCheckedIsThrownAgain() {
        val rules = ThrowingRuleRepository(fx.ruleRepo)
        val service = com.accountingapp.domain.recurring.RecurringService(rules, fx.transactions, fx.accountRepo, fx.categoryRepo)
        val model = RecurringListModel(service, fx.accounts, fx.categories, today = { fx.today })
        model.open()
        model.load()
        rules.readFailure = CancellationException("left the screen")

        assertFailsWith<CancellationException> { model.tapEdit("recurring-1") }
        assertFailsWith<CancellationException> { model.tapDelete("recurring-1") }
    }

    @Test
    fun aCancelledReadOfTheBudgetPageIsThrownAgainNotShownAsAQueryFailure() {
        val budgetRepo = ThrowingBudgetRepository(com.accountingapp.domain.budget.InMemoryBudgetRepository())
        val budgets = com.accountingapp.domain.budget.BudgetService(budgetRepo, fx.accounts, fx.categories, fx.transactionRepo)
        val model = BudgetPageModel(budgets, today = { fx.today })
        model.open()
        budgetRepo.readFailure = CancellationException("left the screen")

        assertFailsWith<CancellationException> { model.load() }
    }

    private val leftTheScreen get() = CancellationException("left the screen")

    private fun recurringListWithOneRule(): Triple<RecurringListModel, ThrowingRuleRepository, String> {
        val rules = ThrowingRuleRepository(fx.ruleRepo)
        val service = com.accountingapp.domain.recurring.RecurringService(rules, fx.transactions, fx.accountRepo, fx.categoryRepo)
        val id = fx.recurring.create(fx.expense(RecurringPeriod.MONTHLY, CalendarDate(2027, 3, 5)), fx.today).rule.id
        val model = RecurringListModel(service, fx.accounts, fx.categories, today = { fx.today })
        model.open()
        model.load()
        return Triple(model, rules, id)
    }

    @Test
    fun aCancelledDeleteOfARecurringRuleIsThrownAgainNotShownAsADeleteFailure() {
        val (model, rules, id) = recurringListWithOneRule()
        model.tapDelete(id)
        assertTrue(model.beginDelete())
        rules.writeFailure = leftTheScreen

        assertFailsWith<CancellationException> { model.confirmDelete() }
    }

    @Test
    fun aCancelledPauseOfARecurringRuleIsThrownAgainNotShownAsAFailure() {
        val (model, rules, id) = recurringListWithOneRule()
        rules.writeFailure = leftTheScreen

        assertFailsWith<CancellationException> { model.pause(id) }
    }

    @Test
    fun aCancelledResumeOfARecurringRuleIsThrownAgainNotShownAsAFailure() {
        val (model, rules, id) = recurringListWithOneRule()
        fx.recurring.pause(id)
        rules.writeFailure = leftTheScreen

        assertFailsWith<CancellationException> { model.resume(id) }
    }

    private class BudgetFixture(val repo: ThrowingBudgetRepository, val accountRepo: ThrowingAccountRepository, val model: BudgetPageModel)

    private fun budgetModelWithThrowingStores(): BudgetFixture {
        val repo = ThrowingBudgetRepository(com.accountingapp.domain.budget.InMemoryBudgetRepository())
        val accountRepo = ThrowingAccountRepository(fx.accountRepo)
        val budgets = com.accountingapp.domain.budget.BudgetService(
            repo, AccountService(accountRepo, InMemoryPointsRecordRepository(), InMemoryCardRepository()), fx.categories, fx.transactionRepo,
        )
        val model = BudgetPageModel(budgets, today = { fx.today })
        model.open()
        model.load()
        return BudgetFixture(repo, accountRepo, model)
    }

    @Test
    fun aCancelledReadWhileABudgetTapOpensItsDialogIsThrownAgainNotShownAsASaveFailure() {
        val f = budgetModelWithThrowingStores()
        f.repo.readFailure = leftTheScreen

        assertFailsWith<CancellationException> { f.model.tapAccount(fx.bank.id) }
    }

    @Test
    fun aCancelledBudgetSaveIsThrownAgainAndTheDialogStaysOpen() {
        val f = budgetModelWithThrowingStores()
        val dialog = (f.model.tapAccount(fx.bank.id) as BudgetTapResult.OpenDialog).dialog
        f.repo.writeFailure = leftTheScreen

        assertFailsWith<CancellationException> { f.model.saveAmount(dialog, "300") }
        assertTrue(f.model.dialogState != null)
    }

    @Test
    fun aCancelledReadOfTheNameAfterABudgetSaveIsThrownAgainNotTakenAsAMissingName() {
        val f = budgetModelWithThrowingStores()
        val dialog = (f.model.tapAccount(fx.bank.id) as BudgetTapResult.OpenDialog).dialog
        f.repo.afterSave = { f.accountRepo.readFailure = leftTheScreen }

        assertFailsWith<CancellationException> { f.model.saveAmount(dialog, "300") }
    }

    // The budget page reloads after a catch-up that generated records (used amounts), but never closes its dialog.

    private fun budgetModel(): BudgetPageModel {
        val budgets = com.accountingapp.domain.budget.BudgetService(
            com.accountingapp.domain.budget.InMemoryBudgetRepository(), fx.accounts, fx.categories, fx.transactionRepo,
        )
        budgets.setAmount(BudgetTarget.account(fx.bank.id), YearMonth(2027, 2), 5_000)
        return BudgetPageModel(budgets, today = { fx.today }).also {
            it.open()
            it.load()
        }
    }

    @Test
    fun theBudgetPageLoadsAgainAfterACatchUpAndShowsTheNewUsedAmount() {
        val model = budgetModel()
        val before = model.state.accounts.first { it.name == "活存" }.usedText
        spend(fx.bank.id, 100, CalendarDate(2027, 2, 10))

        val loading = assertNotNullState(model.reloadAfterCatchUp())
        val after = model.load().accounts.first { it.name == "活存" }.usedText

        assertTrue(loading.loading)
        assertTrue(before != after)
        assertEquals(YearMonth(2027, 2), model.state.month)
    }

    @Test
    fun theBudgetPageDoesNotReloadWhileItsDialogIsOpenAndKeepsTheDialog() {
        val model = budgetModel()
        val tap = model.tapAccount(fx.bank.id)
        assertTrue(tap is BudgetTapResult.OpenDialog)

        assertNull(model.reloadAfterCatchUp())

        assertTrue(model.dialogState != null)
        assertFalse(model.state.loading)
    }

    @Test
    fun theBudgetPageDoesNotReloadWhileALoadIsWaiting() {
        val budgets = com.accountingapp.domain.budget.BudgetService(
            com.accountingapp.domain.budget.InMemoryBudgetRepository(), fx.accounts, fx.categories, fx.transactionRepo,
        )
        val model = BudgetPageModel(budgets, today = { fx.today })
        model.open()

        assertNull(model.reloadAfterCatchUp())
    }

    @Test
    fun theBudgetPageLoadsAgainWhenTheDialogClosesAfterACatchUpThatFinishedBehindIt() {
        val model = budgetModel()
        val before = model.state.accounts.first { it.name == "活存" }.usedText
        model.tapAccount(fx.bank.id)
        spend(fx.bank.id, 100, CalendarDate(2027, 2, 10))
        assertNull(model.reloadAfterCatchUp())

        val loading = assertNotNullState(model.cancelDialog())
        val after = model.load().accounts.first { it.name == "活存" }.usedText

        assertTrue(loading.loading)
        assertNull(model.dialogState)
        assertTrue(before != after)
    }

    @Test
    fun cancellingTheBudgetDialogWithoutACatchUpBehindItLoadsNothing() {
        val model = budgetModel()
        model.tapAccount(fx.bank.id)

        assertNull(model.cancelDialog())

        assertNull(model.dialogState)
        assertFalse(model.state.loading)
    }

    @Test
    fun aCatchUpThatFinishedBehindADialogIsNotRememberedAfterTheDialogSavedAndLoaded() {
        val model = budgetModel()
        val dialog = (model.tapAccount(fx.bank.id) as BudgetTapResult.OpenDialog).dialog
        assertNull(model.reloadAfterCatchUp())
        assertTrue(model.saveAmount(dialog, "300") is BudgetSaveResult.Closed)
        model.load() // the save already loads again

        model.tapAccount(fx.bank.id)

        assertNull(model.cancelDialog())
    }

    private fun assertNotNullState(state: BudgetPageState?): BudgetPageState = state ?: error("expected a reload")
}
