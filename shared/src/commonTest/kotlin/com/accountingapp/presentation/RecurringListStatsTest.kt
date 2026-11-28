package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.account.Account
import com.accountingapp.domain.account.AccountType
import com.accountingapp.domain.category.CategoryType
import com.accountingapp.domain.money.Currency
import com.accountingapp.domain.money.ExchangeRate
import com.accountingapp.domain.recurring.CardRuleWorld
import com.accountingapp.domain.recurring.RecurringPeriod
import com.accountingapp.domain.recurring.RecurringRule
import com.accountingapp.domain.recurring.RecurringRuleDraft
import com.accountingapp.domain.recurring.RecurringRuleRepository
import com.accountingapp.domain.recurring.RecurringService
import com.accountingapp.domain.recurring.RecurringStats
import com.accountingapp.domain.transaction.TransactionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** A rule store whose list read can be told to fail, to test the query failure of the page. */
private class ReadFailingRuleRepository(private val inner: RecurringRuleRepository) : RecurringRuleRepository by inner {
    var failReads = false

    override fun getAll(): List<RecurringRule> {
        if (failReads) throw IllegalStateException("read failed")
        return inner.getAll()
    }
}

/**
 * The totals and charts of the page 週期紀錄 as the list model gives them (週期紀錄.md 用途, 使用流程 step 6, 功能權限; 週期紀錄-清單.md 統計,
 * 計算範例, 圖表, 情境 載入, 圖表的空狀態, 點擊圖表; decisions D-102, D-103, D-105, D-106): which rules count, the names of the parts, and
 * what the page keeps when a query fails. The arithmetic itself is tested in `RecurringStatsTest`.
 */
class RecurringListStatsTest {
    private val w = CardRuleWorld()

    /** The rules that the page reads: the rule store of the world, which can be told to fail its reads. */
    private val rules = ReadFailingRuleRepository(w.ruleRepo)
    private val readService = RecurringService(rules, w.transactions, w.accountRepo, w.categoryRepo, cards = w.cardRepo)
    private val memory = RecurringListMemory()
    private val model = newModel(memory)
    private val start = CalendarDate(2027, 3, 1)

    private val usd: Account = w.accounts.create(
        "美元", AccountType.CURRENT, 100_000, currency = Currency.USD, initialRate = ExchangeRate.parse("31"),
    )
    private val usdSavings: Account = w.accounts.create(
        "美元儲蓄", AccountType.CURRENT, 0, currency = Currency.USD, initialRate = ExchangeRate.parse("30"),
    )
    private val transport = w.categories.add(CategoryType.EXPENSE, "交通")

    private fun newModel(memory: RecurringListMemory) =
        RecurringListModel(readService, w.accounts, w.categories, today = { w.today }, memory = memory, cards = w.cards)

    private fun rate(text: String) = ExchangeRate.parse(text)

    private fun failure(text: String) = ActionOutcome.Failure(text)

    /** Enters the page and reads the rules, as the screen does. */
    private fun opened(): RecurringListState {
        model.open()
        return model.load()
    }

    private fun stats(): RecurringStats = assertNotNull(opened().stats)

    private fun create(draft: RecurringRuleDraft): RecurringRule = w.recurring.create(draft, w.today).rule

    private fun expense(
        amount: Long,
        period: RecurringPeriod = RecurringPeriod.MONTHLY,
        account: Account = w.bank,
        categoryId: String = w.food.id,
        note: String = "",
        rate: ExchangeRate? = null,
        intervalDays: Int? = null,
    ) = RecurringRuleDraft(
        TransactionType.EXPENSE, amount, account.id, null, categoryId, period, start, note, rate = rate, intervalDays = intervalDays,
    )

    private fun income(
        amount: Long,
        period: RecurringPeriod = RecurringPeriod.MONTHLY,
        account: Account = w.bank,
        note: String = "",
        rate: ExchangeRate? = null,
    ) = RecurringRuleDraft(TransactionType.INCOME, amount, account.id, null, w.salary.id, period, start, note, rate = rate)

    private fun transfer(
        from: Account = w.bank,
        to: Account = w.cash,
        amount: Long = 10_000,
        fee: Long = 0,
        rate: ExchangeRate? = null,
        amountIn: Long? = null,
        note: String = "",
    ) = RecurringRuleDraft(
        TransactionType.TRANSFER, amount, from.id, to.id, null, RecurringPeriod.MONTHLY, start, note,
        rate = rate, amountIn = amountIn, fee = fee,
    )

    /** The eight rules of the 計算範例 table of the specification, created in the order of the table. */
    private fun createTheEightRules() {
        create(income(50_000))
        create(income(10_000, account = usd, rate = rate("32")))
        create(expense(1_200, RecurringPeriod.WEEKLY))
        val card = w.card("玉山")
        create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_000, w.bank.id, null, w.food.id, RecurringPeriod.EVERY_N_DAYS, start,
                rate = rate("32.5"), intervalDays = 30, cardId = card.id, consumptionCurrency = Currency.USD,
            ),
        )
        create(expense(100, RecurringPeriod.DAILY))
        create(transfer(amount = 10_000, fee = 30))
        val paused = create(expense(800))
        w.recurring.pause(paused.id)
        val closed = w.accounts.create("舊戶", AccountType.CURRENT, 0)
        create(expense(500, account = closed))
        w.accounts.archive(closed.id)
    }

    // 載入

    @Test
    fun enteringThePageShowsLoadingWithNoFiguresBeforeTheRulesAreRead() {
        val state = model.open()

        assertTrue(state.loading)
        assertNull(state.stats)
        assertNull(model.state.stats)
    }

    @Test
    fun theFirstOpenOfThePageWithNoRuleShowsFourTimesNtZeroAndEmptyCharts() {
        val state = opened()

        val stats = assertNotNull(state.stats)
        assertEquals("尚無週期紀錄", state.emptyText)
        assertEquals("NT$ 0", stats.monthlyIncomeText)
        assertEquals("NT$ 0", stats.monthlyExpenseText)
        assertEquals("NT$ 0", stats.yearlyIncomeText)
        assertEquals("NT$ 0", stats.yearlyExpenseText)
        assertEquals("尚無可統計的規則", stats.barsEmptyText)
        assertEquals("尚無支出規則", stats.expenseEmptyText)
        assertEquals("尚無收入規則", stats.incomeEmptyText)
        assertTrue(stats.expenseParts.isEmpty())
        assertTrue(stats.incomeParts.isEmpty())
        assertNull(state.message)
    }

    @Test
    fun theFirstOpenOfThePageWithRulesShowsTheTotalsTheChartsAndTheList() {
        w.today = CalendarDate(2027, 2, 20)
        createTheEightRules()

        val state = opened()

        assertEquals(8, state.rows.size)
        assertNull(state.emptyText)
        assertNull(state.message)
        assertEquals("NT$ 8,601", assertNotNull(state.stats).monthlyExpenseText)
    }

    // 計算範例

    @Test
    fun theEightRulesOfTheExampleGiveTheFourTotalsOfTheSpecification() {
        createTheEightRules()

        val stats = stats()

        assertEquals("NT$ 638,400", stats.yearlyIncomeText)
        assertEquals("NT$ 53,200", stats.monthlyIncomeText)
        assertEquals("NT$ 103,214", stats.yearlyExpenseText)
        assertEquals("NT$ 8,601", stats.monthlyExpenseText)
    }

    @Test
    fun theEightRulesOfTheExampleGiveTheBarsAndTheRings() {
        createTheEightRules()

        val stats = stats()

        assertEquals(listOf("每月收入 NT$ 53,200", "每月支出 NT$ 8,601"), stats.monthlyBars.map { it.tapText })
        assertEquals(listOf("每年收入 NT$ 638,400", "每年支出 NT$ 103,214"), stats.yearlyBars.map { it.tapText })
        assertEquals(
            listOf("餐飲 NT$ 5,200（60.5%）", "餐飲 NT$ 3,042（35.4%）", "餐飲 NT$ 330（3.8%）", "手續費 NT$ 30（0.3%）"),
            stats.expenseParts.map { it.tapText },
        )
        assertEquals(listOf("薪資 NT$ 50,000（94.0%）", "薪資 NT$ 3,200（6.0%）"), stats.incomeParts.map { it.tapText })
        assertNull(stats.barsEmptyText)
        assertNull(stats.expenseEmptyText)
        assertNull(stats.incomeEmptyText)
    }

    // 哪些規則計入

    @Test
    fun aPausedRuleDoesNotCount() {
        create(expense(100))
        val paused = create(expense(1_000))
        w.recurring.pause(paused.id)
        create(income(200))
        val pausedIncome = create(income(5_000))
        w.recurring.pause(pausedIncome.id)

        val stats = stats()

        assertEquals(1_200, stats.yearlyExpense)
        assertEquals(2_400, stats.yearlyIncome)
        assertEquals(1, stats.expenseParts.size)
        assertEquals(1, stats.incomeParts.size)
    }

    @Test
    fun aRuleOfAnArchivedAccountDoesNotCount() {
        create(expense(100))
        val closed = w.accounts.create("舊戶", AccountType.CURRENT, 0)
        create(expense(1_000, account = closed))
        create(income(5_000, account = closed))
        w.accounts.archive(closed.id)

        val stats = stats()

        assertEquals(1_200, stats.yearlyExpense)
        assertEquals(0, stats.yearlyIncome)
    }

    @Test
    fun aTransferRuleWithAFeeDoesNotCountWhenTheTargetAccountIsArchived() {
        create(expense(100))
        val closed = w.accounts.create("舊戶", AccountType.CURRENT, 0)
        create(transfer(to = closed, fee = 30))
        w.accounts.archive(closed.id)

        val stats = stats()

        assertEquals(1_200, stats.yearlyExpense)
        assertEquals(1, stats.expenseParts.size)
    }

    @Test
    fun aTransferRuleWithAFeeDoesNotCountWhenTheSourceAccountIsArchived() {
        create(expense(100))
        val closed = w.accounts.create("舊戶", AccountType.CURRENT, 0)
        create(transfer(from = closed, to = w.cash, fee = 30))
        assertEquals(2, opened().rows.size)
        assertEquals(1_560, stats().yearlyExpense)
        w.accounts.archive(closed.id)

        val stats = stats()

        assertEquals(1_200, stats.yearlyExpense)
        assertEquals(100, stats.monthlyExpense)
        assertEquals(0, stats.yearlyIncome)
        assertEquals(0, stats.monthlyIncome)
        assertEquals(listOf("餐飲"), stats.expenseParts.map { it.name })
        assertTrue(stats.incomeParts.isEmpty())
    }

    @Test
    fun aRuleOfADisabledCategoryDoesNotCount() {
        create(expense(100))
        create(expense(1_000, categoryId = transport.id))
        w.categories.disable(transport.id)

        val stats = stats()

        assertEquals(1_200, stats.yearlyExpense)
        assertEquals(listOf("餐飲"), stats.expenseParts.map { it.name })
    }

    @Test
    fun aRuleOfAnArchivedCardDoesNotCount() {
        create(expense(100))
        val card = w.card("玉山")
        create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_000, w.bank.id, null, w.food.id, RecurringPeriod.MONTHLY, start,
                cardId = card.id, consumptionCurrency = Currency.TWD,
            ),
        )
        assertEquals(13_200, stats().yearlyExpense)
        w.cards.archive(card.id)

        val stats = stats()

        assertEquals(1_200, stats.yearlyExpense)
    }

    @Test
    fun aRuleOfARestoredAccountCountsAgain() {
        val closed = w.accounts.create("舊戶", AccountType.CURRENT, 0)
        create(expense(1_000, account = closed))
        w.accounts.archive(closed.id)
        assertEquals(0, stats().yearlyExpense)
        w.accounts.unarchive(closed.id)

        assertEquals(12_000, stats().yearlyExpense)
    }

    @Test
    fun onlyTheFeeOfATransferRuleCountsNotItsAmount() {
        create(transfer(amount = 10_000, fee = 30))

        val stats = stats()

        assertEquals(360, stats.yearlyExpense)
        assertEquals(0, stats.yearlyIncome)
        assertEquals(30, stats.monthlyExpense)
    }

    @Test
    fun aTransferRuleWithoutAFeeCountsNothingAndIsNotAPart() {
        create(transfer(amount = 10_000, fee = 0))

        val stats = stats()

        assertEquals(RecurringStats.Empty, stats)
    }

    @Test
    fun onlyTransferRulesWithoutAFeeGiveTheExpenseEmptyStateAndTheBarsEmptyState() {
        create(transfer(fee = 0))
        create(transfer(fee = 0, to = w.otherBank))

        val stats = stats()

        assertEquals("尚無支出規則", stats.expenseEmptyText)
        assertEquals("尚無收入規則", stats.incomeEmptyText)
        assertEquals("尚無可統計的規則", stats.barsEmptyText)
        assertTrue(stats.expenseParts.isEmpty())
    }

    // 新台幣金額

    @Test
    fun aForeignAccountRuleCountsItsAmountTimesTheRateOfTheRule() {
        // USD 100.00 x 32 x 12 = 38,400 income; USD 10.00 x 31.5 x 12 = 3,780 expense.
        create(income(10_000, account = usd, rate = rate("32")))
        create(expense(1_000, account = usd, rate = rate("31.5")))

        val stats = stats()

        assertEquals(38_400, stats.yearlyIncome)
        assertEquals(3_780, stats.yearlyExpense)
    }

    @Test
    fun aForeignCardRuleCountsItsConsumptionAmountTimesTheRateOfTheRule() {
        val card = w.card("玉山")
        create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_000, w.bank.id, null, w.food.id, RecurringPeriod.MONTHLY, start,
                rate = rate("32.5"), cardId = card.id, consumptionCurrency = Currency.USD,
            ),
        )

        // The account of the rule is in TWD; the amount is USD 10.00 x 32.5 x 12 = 3,900.
        assertEquals(3_900, stats().yearlyExpense)
    }

    @Test
    fun aTwdCardRuleCountsItsAmountAsItIs() {
        val card = w.card("玉山")
        create(
            RecurringRuleDraft(
                TransactionType.EXPENSE, 1_000, w.bank.id, null, w.food.id, RecurringPeriod.MONTHLY, start,
                cardId = card.id, consumptionCurrency = Currency.TWD,
            ),
        )

        assertEquals(12_000, stats().yearlyExpense)
    }

    @Test
    fun theFeeOfATransferFromATwdAccountIsCountedAsItIsEvenWhenTheRuleHasARate() {
        create(transfer(from = w.bank, to = usd, amount = 3_200, fee = 30, rate = rate("32"), amountIn = 10_000))

        assertEquals(360, stats().yearlyExpense)
    }

    @Test
    fun theFeeOfATransferFromAForeignAccountIsTheFeeTimesTheRateOfTheRule() {
        // USD 1.50 x 32 = NT$ 48 a month, 576 a year.
        create(transfer(from = usd, to = w.bank, amount = 10_000, fee = 150, rate = rate("32"), amountIn = 3_200))

        val stats = stats()

        assertEquals(576, stats.yearlyExpense)
        assertEquals(48, stats.monthlyExpense)
        assertEquals(0, stats.yearlyIncome)
    }

    @Test
    fun theFeeOfATransferBetweenTwoAccountsOfOneForeignCurrencyUsesTheRateOfTheRule() {
        // USD 1.00 x 31.8 = NT$ 31.8 a month, 381.6 a year.
        create(transfer(from = usd, to = usdSavings, amount = 10_000, fee = 100, rate = rate("31.8")))

        val stats = stats()

        assertEquals(382, stats.yearlyExpense)
        assertEquals(32, stats.monthlyExpense)
    }

    @Test
    fun aRuleEveryNDaysCountsTheDaysOfItsInterval() {
        create(expense(100, RecurringPeriod.EVERY_N_DAYS, intervalDays = 30))

        // 100 x 365 / 30 = 1,216.67
        assertEquals(1_217, stats().yearlyExpense)
    }

    // 環形圖的名稱

    @Test
    fun thePartOfARuleIsNamedByItsCategory() {
        create(expense(100, categoryId = transport.id))
        create(income(5_000))

        val stats = stats()

        assertEquals(listOf("交通"), stats.expenseParts.map { it.name })
        assertEquals(listOf("薪資"), stats.incomeParts.map { it.name })
    }

    @Test
    fun theNameOfAPartHasTheNoteInBracketsWhenTheRuleHasANote() {
        create(expense(100, note = "午餐"))
        create(income(5_000, note = "年終"))

        val stats = stats()

        assertEquals(listOf("餐飲（午餐）"), stats.expenseParts.map { it.name })
        assertEquals(listOf("薪資（年終）"), stats.incomeParts.map { it.name })
        assertEquals("餐飲（午餐） NT$ 100（100.0%）", stats.expenseParts.single().tapText)
    }

    @Test
    fun aNoteWithLineBreaksIsOneLineInTheNameOfAPart() {
        create(expense(100, note = "午餐\n便當"))

        assertEquals("餐飲（午餐 便當）", stats().expenseParts.single().name)
    }

    @Test
    fun aBlankNoteAddsNothingToTheNameOfAPart() {
        create(expense(100, note = "   "))

        assertEquals("餐飲", stats().expenseParts.single().name)
    }

    @Test
    fun theFeeOfATransferRuleIsAPartNamedFeeAndTheNoteOfTheRuleFollowsIt() {
        create(transfer(fee = 30))
        create(transfer(fee = 60, note = "月付"))

        val names = stats().expenseParts.map { it.name }

        assertEquals(listOf("手續費（月付）", "手續費"), names)
    }

    @Test
    fun twoRulesOfOneCategoryAreTwoPartsToTellApartByTheirNotes() {
        create(expense(100, note = "早餐"))
        create(expense(200, note = "晚餐"))

        assertEquals(listOf("餐飲（晚餐）", "餐飲（早餐）"), stats().expenseParts.map { it.name })
    }

    @Test
    fun sevenExpenseRulesGiveFivePartsAndOther() {
        (1..7).forEach { create(expense(it * 100L, note = "n$it")) }

        val parts = stats().expenseParts

        assertEquals(6, parts.size)
        assertEquals(listOf("餐飲（n7）", "餐飲（n6）", "餐飲（n5）", "餐飲（n4）", "餐飲（n3）", "其他"), parts.map { it.name })
        assertEquals(300, parts.last().amount)
    }

    @Test
    fun aTransferRuleWithoutAFeeDoesNotTakeOneOfTheFiveParts() {
        create(transfer(fee = 0))
        (1..5).forEach { create(expense(it * 100L, note = "n$it")) }

        val parts = stats().expenseParts

        assertEquals(5, parts.size)
        assertTrue(parts.none { it.isOther })
    }

    // 統計隨清單更新

    @Test
    fun theTotalsFollowTheRulesAfterAPauseAndAResume() {
        val rule = create(expense(1_000))
        assertEquals(12_000, stats().yearlyExpense)

        assertTrue(model.beginAction())
        model.pause(rule.id)
        val paused = model.load()
        assertEquals(RecurringStats.Empty, paused.stats)

        assertTrue(model.beginAction())
        model.resume(rule.id)
        val resumed = model.load()
        assertEquals(12_000, assertNotNull(resumed.stats).yearlyExpense)
    }

    @Test
    fun rulesThatAllAreOnPauseKeepTheirRowsAndTheTableEmptyTextStaysUnset() {
        val paidOut = create(expense(1_000))
        val paidIn = create(income(500))
        opened()

        assertTrue(model.beginAction())
        model.pause(paidOut.id)
        model.load()
        assertTrue(model.beginAction())
        model.pause(paidIn.id)
        val state = model.load()

        assertEquals(2, state.rows.size)
        assertNull(state.emptyText)
        assertEquals(RecurringStats.Empty, state.stats)
        assertEquals(0, assertNotNull(state.stats).yearlyExpense)
        assertEquals(0, assertNotNull(state.stats).monthlyIncome)
        assertTrue(state.stats!!.expenseParts.isEmpty())
        assertTrue(state.stats!!.incomeParts.isEmpty())
    }

    @Test
    fun theTotalsFollowTheRulesAfterADelete() {
        val rule = create(expense(1_000))
        create(income(500))
        opened()

        model.tapDelete(rule.id)
        model.beginDelete()
        model.confirmDelete()
        val state = model.load()

        assertEquals(0, assertNotNull(state.stats).yearlyExpense)
        assertEquals(6_000, assertNotNull(state.stats).yearlyIncome)
    }

    @Test
    fun theTotalsFollowTheRulesAfterACatchUpReload() {
        create(expense(1_000))
        opened()
        create(income(500))

        assertNotNull(model.reloadAfterCatchUp())
        val state = model.load()

        assertEquals(6_000, assertNotNull(state.stats).yearlyIncome)
    }

    // 查詢失敗

    @Test
    fun aFailedQueryOnTheFirstEntryShowsNoFiguresAndTheFailureText() {
        create(expense(1_000))
        rules.failReads = true
        model.open()

        val state = model.load()

        assertNull(state.stats)
        assertTrue(state.rows.isEmpty())
        assertFalse(state.loading)
        assertEquals(failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun aFailedQueryOnALaterEntryKeepsTheTotalsAndTheChartsOfTheLastSuccess() {
        create(expense(1_000))
        create(income(500))
        val success = opened()
        val laterVisit = newModel(memory)
        laterVisit.open()
        rules.failReads = true

        val state = laterVisit.load()

        assertEquals(success.stats, state.stats)
        assertEquals(12_000, assertNotNull(state.stats).yearlyExpense)
        assertEquals(success.rows, state.rows)
        assertEquals(failure("查詢失敗，請重新操作。"), state.message)
    }

    @Test
    fun aFailedQueryAfterARuleChangeKeepsTheFiguresOfTheLastSuccessNotTheNewRules() {
        create(expense(1_000))
        opened()
        create(expense(2_000))
        val laterVisit = newModel(memory)
        laterVisit.open()
        rules.failReads = true

        val state = laterVisit.load()

        assertEquals(12_000, assertNotNull(state.stats).yearlyExpense)
    }

    @Test
    fun aLaterLoadThatSucceedsClearsTheFailureAndFollowsTheNewRules() {
        create(expense(1_000))
        opened()
        val laterVisit = newModel(memory)
        laterVisit.open()
        rules.failReads = true
        val failed = laterVisit.load()
        assertEquals(failure("查詢失敗，請重新操作。"), failed.message)
        assertEquals(12_000, assertNotNull(failed.stats).yearlyExpense)
        rules.failReads = false
        create(income(500))
        create(expense(2_000))

        val enteredAgain = newModel(memory)
        enteredAgain.open()
        val state = enteredAgain.load()

        assertNull(state.message)
        assertFalse(state.loading)
        assertEquals(3, state.rows.size)
        assertEquals(36_000, assertNotNull(state.stats).yearlyExpense)
        assertEquals(6_000, assertNotNull(state.stats).yearlyIncome)
        assertEquals(3_000, assertNotNull(state.stats).monthlyExpense)
        assertEquals(500, assertNotNull(state.stats).monthlyIncome)
    }

    @Test
    fun aFailedFirstEntryFollowedByASuccessfulLoadShowsTheFiguresWithNoMessage() {
        create(expense(1_000))
        rules.failReads = true
        model.open()
        assertEquals(failure("查詢失敗，請重新操作。"), model.load().message)
        rules.failReads = false

        val state = opened()

        assertNull(state.message)
        assertEquals(1, state.rows.size)
        assertEquals(12_000, assertNotNull(state.stats).yearlyExpense)
    }

    @Test
    fun aFailedQueryThatFollowsAnEmptySuccessKeepsTheZeroTotals() {
        opened()
        val laterVisit = newModel(memory)
        laterVisit.open()
        rules.failReads = true

        val state = laterVisit.load()

        assertEquals(RecurringStats.Empty, state.stats)
        assertEquals("尚無週期紀錄", state.emptyText)
    }
}
