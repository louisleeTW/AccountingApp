package com.accountingapp.presentation

import com.accountingapp.domain.CalendarDate
import com.accountingapp.domain.ChartsFixture
import com.accountingapp.domain.YearMonth
import com.accountingapp.domain.card.Card
import com.accountingapp.domain.card.CardRepository
import com.accountingapp.domain.transaction.Transaction
import com.accountingapp.domain.transaction.TransactionRepository
import kotlinx.coroutines.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * The page states and the texts of the three month charts (月度檢視-月份清單.md 圖表; frames `stage-4 月份圖表 ...`): the ring with its
 * type switch, the bars, the line, each empty state, the tap texts, and the loading and failure states of the chart view.
 */
class MonthlyChartViewTest {
    private val fx = ChartsFixture()

    private val september = YearMonth(2026, 9)
    private val october = YearMonth(2026, 10)
    private val november = YearMonth(2026, 11)

    private val records = ReadHooks(fx.transactionRepo)

    private fun viewModel() = MonthlyChartsViewModel(fx.service(transactions = records))

    private fun page(): MonthlyChartsPageModel = MonthlyChartsPageModel(viewModel(), october)

    private val failed = UserMessage(QUERY_FAILED_MESSAGE, isError = true, serial = 1)

    /** A record repository that counts its reads, runs one action when the next read starts, and fails or is cancelled on demand. */
    private class ReadHooks(private val inner: TransactionRepository) : TransactionRepository by inner {
        var reads = 0
        var fail = false
        var cancel = false
        var onRead: (() -> Unit)? = null

        private fun start() {
            reads++
            onRead?.let {
                onRead = null
                it()
            }
            if (cancel) throw CancellationException("cancelled")
            if (fail) throw IllegalStateException("cannot read")
        }

        override fun getAll(): List<Transaction> {
            start()
            return inner.getAll()
        }

        override fun getAllWithItems(): List<Transaction> {
            start()
            return inner.getAllWithItems()
        }
    }

    // ---- the texts ----

    @Test
    fun theFixedTextsOfTheChartViewAreTheOnesOfTheDocument() {
        assertEquals("分類收支佔比", MonthlyChartTexts.RING_TITLE)
        assertEquals("近 12 個月收支", MonthlyChartTexts.BARS_TITLE)
        assertEquals("淨資產走勢", MonthlyChartTexts.LINE_TITLE)
        assertEquals("本月無資料", MonthlyChartTexts.RING_EMPTY)
        assertEquals("近 12 個月無資料", MonthlyChartTexts.BARS_EMPTY)
        assertEquals("無資料", MonthlyChartTexts.LINE_EMPTY)
        assertEquals("淨資產", MonthlyChartTexts.NET_ASSETS)
        assertEquals(listOf("支出", "收入"), ChartType.entries.map { it.label })
        assertEquals(ChartType.EXPENSE, ChartType.entries.first())
    }

    @Test
    fun theRingBlocksOfTheExampleShowNameAmountPercentageAndTheTapText() {
        fx.addSeptemberRingExample()

        val ring = viewModel().load(september).expense

        assertEquals(
            listOf(
                listOf("餐飲", "NT$ 3,000", "37.0%", "餐飲 NT$ 3,000 37.0%"),
                listOf("交通", "NT$ 1,500", "18.5%", "交通 NT$ 1,500 18.5%"),
                listOf("購物", "NT$ 1,200", "14.8%", "購物 NT$ 1,200 14.8%"),
                listOf("娛樂", "NT$ 900", "11.1%", "娛樂 NT$ 900 11.1%"),
                listOf("醫療", "NT$ 800", "9.9%", "醫療 NT$ 800 9.9%"),
                listOf("其他", "NT$ 700", "8.6%", "其他 NT$ 700 8.6%"),
            ),
            ring.blocks.map { listOf(it.name, it.amountText, it.percentText, it.tapText) },
        )
        assertEquals("NT$ 8,100", ring.totalText)
        assertNull(ring.emptyText)
    }

    @Test
    fun theRingBlocksHoldTheAmountsAndThePercentageInTenthsForTheDrawing() {
        fx.addSeptemberRingExample()

        val blocks = viewModel().load(september).expense.blocks

        assertEquals(listOf(3_000L, 1_500L, 1_200L, 900L, 800L, 700L), blocks.map { it.amount })
        assertEquals(listOf(370, 185, 148, 111, 99, 86), blocks.map { it.percentTenths })
        assertEquals(listOf(false, false, false, false, false, true), blocks.map { it.isOthers })
    }

    @Test
    fun theIncomeRingOfExampleTwoShowsTheThousandsSeparatorAndTheTapText() {
        fx.addExampleTwo()

        val ring = viewModel().load(october).income

        assertEquals(
            listOf("薪資 NT$ 50,000 99.3%", "其他 NT$ 300 0.6%", "信用卡回饋 NT$ 30 0.1%"),
            ring.blocks.map { it.tapText },
        )
        assertEquals("NT$ 50,330", ring.totalText)
    }

    @Test
    fun theBarsGiveTheMonthLabelAsYyMmAndTheTapTextWithMonthTypeAndAmount() {
        fx.addExampleTwo()

        val bars = viewModel().load(october).bars

        assertNull(bars.emptyText)
        assertEquals(12, bars.items.size)
        assertEquals("25/11", bars.items.first().label)
        assertEquals("25/12", bars.items[1].label)
        assertEquals("26/01", bars.items[2].label)
        val last = bars.items.last()
        assertEquals("26/10", last.label)
        assertEquals(50_330L, last.income)
        assertEquals(3_640L, last.expense)
        assertEquals("2026/10 收入 NT$ 50,330", last.incomeTapText)
        assertEquals("2026/10 支出 NT$ 3,640", last.expenseTapText)
        assertEquals("2025/11 收入 NT$ 0", bars.items.first().incomeTapText)
        assertEquals("2025/11 支出 NT$ 0", bars.items.first().expenseTapText)
    }

    @Test
    fun theYearInTheBarLabelHasTwoDigitsAlsoBelowTen() {
        val items = MonthlyChartsViewModel(fx.service()).load(YearMonth(2005, 3)).bars.items

        assertEquals("04/04", items.first().label)
        assertEquals("05/03", items.last().label)
    }

    @Test
    fun theLinePointsGiveTheTapTextWithMonthAndNetAssets() {
        fx.addExampleTwo()

        val line = viewModel().load(october).line

        assertNull(line.emptyText)
        assertEquals(12, line.points.size)
        val last = line.points.last()
        assertEquals("26/10", last.label)
        assertEquals(61_840L, last.netAssets)
        assertEquals("2026/10 淨資產 NT$ 61,840", last.tapText)
        assertEquals("2026/09 淨資產 NT$ 15,100", line.points[10].tapText)
    }

    @Test
    fun aNegativeNetAssetsTextStartsWithAMinusSign() {
        fx.cardExpense(october, 5, 25_000, "餐飲")

        val last = viewModel().load(october).line.points.last()

        assertEquals(-14_750L, last.netAssets)
        assertEquals("2026/10 淨資產 -NT$ 14,750", last.tapText)
    }

    @Test
    fun theStateHoldsTheMonthTextOfTheLoadedMonth() {
        assertEquals("2026/10", viewModel().load(october).monthText)
        assertEquals("2027/01", viewModel().load(YearMonth(2027, 1)).monthText)
    }

    // ---- the empty states ----

    @Test
    fun withNoDataTheThreeChartsShowTheirEmptyTexts() {
        val state = viewModel().load(october)

        assertEquals("本月無資料", state.expense.emptyText)
        assertEquals("本月無資料", state.income.emptyText)
        assertTrue(state.expense.blocks.isEmpty())
        assertEquals("近 12 個月無資料", state.bars.emptyText)
        assertEquals("無資料", state.line.emptyText)
        assertTrue(state.line.points.isEmpty())
    }

    @Test
    fun aMonthWithOnlyIncomeShowsTheEmptyTextForTheExpenseRingOnly() {
        fx.income(october, 25, 50_000, "薪資")

        val state = viewModel().load(october)

        assertEquals("本月無資料", state.expense.emptyText)
        assertNull(state.income.emptyText)
        assertEquals(1, state.income.blocks.size)
    }

    @Test
    fun aMonthWithOnlyExpenseShowsTheEmptyTextForTheIncomeRingOnly() {
        fx.expense(october, 3, 120, "餐飲")

        val state = viewModel().load(october)

        assertNull(state.expense.emptyText)
        assertEquals("本月無資料", state.income.emptyText)
    }

    @Test
    fun eachChartDecidesItsEmptyStateAlone_aRecordOfAnEarlierMonthGivesBarsButNoRing() {
        fx.expense(YearMonth(2026, 5), 3, 120, "餐飲") // in the window, not in the selected month

        val state = viewModel().load(october)

        assertEquals("本月無資料", state.expense.emptyText)
        assertEquals("本月無資料", state.income.emptyText)
        assertNull(state.bars.emptyText)
    }

    @Test
    fun eachChartDecidesItsEmptyStateAlone_onlyTheLineHasData() {
        fx.cash

        val state = viewModel().load(october)

        assertEquals("本月無資料", state.expense.emptyText)
        assertEquals("本月無資料", state.income.emptyText)
        assertEquals("近 12 個月無資料", state.bars.emptyText)
        assertNull(state.line.emptyText)
        assertEquals(12, state.line.points.size)
    }

    @Test
    fun aLoadedStateWithDataInEveryChartHasNoEmptyText() {
        fx.addExampleTwo()

        val state = viewModel().load(october)

        assertNull(state.expense.emptyText)
        assertNull(state.income.emptyText)
        assertNull(state.bars.emptyText)
        assertNull(state.line.emptyText)
    }

    // ---- the type switch of the ring ----

    @Test
    fun theRingShowsTheExpenseByDefault() {
        fx.addExampleTwo()
        val page = page()

        val state = page.load(october, ticket = 1)

        assertEquals(ChartType.EXPENSE, state.type)
        assertEquals("購物", state.ring?.blocks?.first()?.name)
        assertEquals("NT$ 3,640", state.ring?.totalText)
    }

    @Test
    fun theSwitchToIncomeShowsTheIncomeCategoriesWithoutReadingAgain() {
        fx.addExampleTwo()
        val page = page()
        val loaded = page.load(october, ticket = 1)
        val readsBefore = records.reads

        val state = page.selectType(ChartType.INCOME)

        assertEquals(ChartType.INCOME, state.type)
        assertEquals(listOf("薪資", "其他", "信用卡回饋"), state.ring?.blocks?.map { it.name })
        assertEquals(readsBefore, records.reads)
        assertSame(loaded.content, state.content)
        assertEquals(october, state.month)
    }

    @Test
    fun theSwitchToATypeWithNoRecordShowsTheEmptyRingOfThatTypeAndNoBlockOfTheOtherType() {
        fx.income(october, 25, 50_000, "薪資")
        val page = page()
        val loaded = page.load(october, ticket = 1)

        // Run A: the default type is the expense, which has no record.
        assertEquals(ChartType.EXPENSE, loaded.type)
        assertTrue(loaded.ring?.blocks?.isEmpty() == true)
        assertEquals("本月無資料", loaded.ring?.emptyText)

        val income = page.selectType(ChartType.INCOME)

        assertEquals(listOf(listOf("薪資", "NT$ 50,000", "100.0%")), income.ring?.blocks?.map { listOf(it.name, it.amountText, it.percentText) })
        assertNull(income.ring?.emptyText)
        assertNull(income.content?.bars?.emptyText)
        assertNull(income.content?.line?.emptyText)

        val back = page.selectType(ChartType.EXPENSE)

        assertTrue(back.ring?.blocks?.isEmpty() == true)
        assertEquals("本月無資料", back.ring?.emptyText)
    }

    @Test
    fun theSwitchToTheIncomeTypeOfAMonthWithOnlyExpensesShowsTheEmptyRingAndNoBlockOfTheExpense() {
        fx.expense(october, 3, 120, "餐飲")
        val page = page()
        val loaded = page.load(october, ticket = 1)

        assertEquals(listOf(listOf("餐飲", "NT$ 120", "100.0%")), loaded.ring?.blocks?.map { listOf(it.name, it.amountText, it.percentText) })

        val income = page.selectType(ChartType.INCOME)

        assertEquals(ChartType.INCOME, income.type)
        assertTrue(income.ring?.blocks?.isEmpty() == true)
        assertEquals("本月無資料", income.ring?.emptyText)
        assertNull(income.content?.bars?.emptyText)
    }

    @Test
    fun theSwitchOfTheTypeInAMonthWithNoRecordShowsTheEmptyRingForBothTypes() {
        fx.expense(YearMonth(2026, 11), 3, 120, "餐飲")
        fx.income(YearMonth(2026, 9), 3, 500, "薪資")
        val page = page()
        page.load(YearMonth(2026, 12), ticket = 1)

        val expense = page.state.ring
        val income = page.selectType(ChartType.INCOME).ring

        assertEquals("本月無資料", expense?.emptyText)
        assertEquals("本月無資料", income?.emptyText)
        assertTrue(expense?.blocks?.isEmpty() == true)
        assertTrue(income?.blocks?.isEmpty() == true)
    }

    @Test
    fun theSwitchBackToExpenseShowsTheExpenseCategoriesAgain() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        page.selectType(ChartType.INCOME)

        val state = page.selectType(ChartType.EXPENSE)

        assertEquals(ChartType.EXPENSE, state.type)
        assertEquals("購物", state.ring?.blocks?.first()?.name)
    }

    @Test
    fun theSelectedTypeStaysAfterAMonthSwitch() {
        fx.addExampleTwo()
        fx.income(november, 2, 700, "薪資")
        val page = page()
        page.load(october, ticket = 1)
        page.selectType(ChartType.INCOME)

        val state = page.load(november, ticket = 2)

        assertEquals(ChartType.INCOME, state.type)
        assertEquals(november, state.month)
        assertEquals(listOf("薪資 NT$ 700 100.0%"), state.ring?.blocks?.map { it.tapText })
    }

    @Test
    fun theSelectedTypeStaysWhenTheNextLoadFails() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        page.selectType(ChartType.INCOME)
        records.fail = true

        val state = page.load(november, ticket = 2)

        assertEquals(ChartType.INCOME, state.type)
        assertEquals(listOf("薪資", "其他", "信用卡回饋"), state.ring?.blocks?.map { it.name })
    }

    @Test
    fun enteringThePageAgainStartsWithTheExpenseTypeAndWithoutTheEarlierCharts() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        page.selectType(ChartType.INCOME)

        val state = page.open(october)

        assertEquals(ChartType.EXPENSE, state.type)
        assertNull(state.content)
        assertNull(state.ring)
        assertNull(state.message)
    }

    @Test
    fun aFailedFirstLoadOfTheNextVisitShowsNoChartsOfTheEarlierVisit() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        page.open(october)
        records.fail = true

        val state = page.load(november, ticket = 2)

        assertNull(state.content)
        assertEquals(november, state.month)
        assertEquals(failed.text, state.message?.text)
    }

    @Test
    fun theTypeSwitchBeforeTheFirstLoadEndedKeepsTheTypeForTheCharts() {
        fx.addExampleTwo()
        val page = page()
        page.selectType(ChartType.INCOME)

        val state = page.load(october, ticket = 1)

        assertEquals(ChartType.INCOME, state.type)
        assertEquals("薪資", state.ring?.blocks?.first()?.name)
    }

    // ---- loading and failure ----

    @Test
    fun aNewPageModelHoldsTheGivenMonthAndNoCharts() {
        val page = page()

        assertEquals(october, page.state.month)
        assertEquals("2026/10", page.state.monthText)
        assertNull(page.state.content)
        assertNull(page.state.message)
        assertEquals(ChartType.EXPENSE, page.state.type)
    }

    @Test
    fun aLoadThatWorksShowsTheChartsOfTheMonthAndNoMessage() {
        fx.addExampleTwo()
        val page = page()

        val state = page.load(october, ticket = 1)

        assertEquals(october, state.month)
        assertNull(state.message)
        assertEquals(viewModel().load(october), state.content)
        assertEquals(state, page.state)
    }

    @Test
    fun theThreeChartsComeFromOneReadOfTheRecords() {
        fx.addExampleTwo()
        val page = page()

        page.load(october, ticket = 1)

        assertEquals(1, records.reads)
    }

    @Test
    fun aFailedLoadAfterAGoodOneKeepsTheLastChartsAndTheLastMonthAndGivesTheErrorMessage() {
        fx.addExampleTwo()
        val page = page()
        val good = page.load(october, ticket = 1)
        records.fail = true

        val state = page.load(november, ticket = 2)

        assertEquals(good.content, state.content)
        assertEquals(october, state.month)
        assertEquals("2026/10", state.monthText)
        assertEquals(failed, state.message)
        assertEquals("查詢失敗，請重新操作。", state.message?.text)
        assertTrue(state.message?.isError == true)
    }

    @Test
    fun theFirstLoadThatFailsShowsNoChartsAndKeepsTheSelectedMonth() {
        fx.addExampleTwo()
        val page = page()
        records.fail = true

        val state = page.load(november, ticket = 1)

        assertNull(state.content)
        assertNull(state.ring)
        assertEquals(november, state.month)
        assertEquals(failed, state.message)
    }

    @Test
    fun afterAFirstFailureASecondFailureStaysOnTheMonthThatWasSelected() {
        val page = page()
        records.fail = true
        page.load(october, ticket = 1)

        val state = page.load(november, ticket = 2)

        assertNull(state.content)
        assertEquals(november, state.month)
    }

    @Test
    fun aLoadThatWorksAfterAFailureShowsTheNewChartsAndClearsTheMessage() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        records.fail = true
        page.load(november, ticket = 2)
        records.fail = false

        val state = page.load(november, ticket = 3)

        assertEquals(november, state.month)
        assertEquals(viewModel().load(november), state.content)
        assertNull(state.message)
    }

    @Test
    fun aSecondFailureWithTheSameTextIsAnotherMessageSoTheScreenShowsItAgain() {
        val page = page()
        records.fail = true

        val first = page.load(october, ticket = 1).message
        val second = page.load(october, ticket = 2).message

        assertEquals(failed, first)
        assertEquals(UserMessage(QUERY_FAILED_MESSAGE, isError = true, serial = 2), second)
        assertNotEquals(first, second)
    }

    @Test
    fun theMessageSerialKeepsGrowingAcrossASuccessAndAnotherPageVisit() {
        val page = page()
        records.fail = true
        page.load(october, ticket = 1)
        page.load(october, ticket = 2)
        records.fail = false
        page.load(october, ticket = 3)
        page.open(october)
        records.fail = true

        val message = page.load(october, ticket = 4).message

        assertEquals(3L, message?.serial)
    }

    @Test
    fun aCancelledLoadIsNoFailureAndChangesNothing() {
        fx.addExampleTwo()
        val page = page()
        val good = page.load(october, ticket = 1)
        records.cancel = true

        assertFailsWith<CancellationException> { page.load(november, ticket = 2) }

        assertEquals(good, page.state)
        assertNull(page.state.message)
    }

    @Test
    fun aLoadThatEndsAfterANewerLoadFinishedIsDropped() {
        fx.addExampleTwo()
        val page = page()
        // While the load of 2026/10 (ticket 1) reads, the newer load of 2026/11 (ticket 2) starts and ends.
        records.onRead = { page.load(november, ticket = 2) }

        val late = page.load(october, ticket = 1)

        assertEquals(november, late.month)
        assertEquals(viewModel().load(november), late.content)
        assertEquals(late, page.state)
    }

    @Test
    fun aLoadThatEndsWhileANewerLoadStillReadsChangesNothing() {
        fx.addExampleTwo()
        val page = page()
        val before = page.state
        val endedWhileTheNewerReads = mutableListOf<MonthlyChartsPageState>()
        // The newer load (ticket 2) is reading when the older one (ticket 1) starts and ends inside its read.
        records.onRead = { endedWhileTheNewerReads += page.load(october, ticket = 1) }

        val newer = page.load(november, ticket = 2)

        assertEquals(listOf(before), endedWhileTheNewerReads)
        assertEquals(november, newer.month)
        assertEquals(viewModel().load(november), newer.content)
    }

    @Test
    fun aFailureOfAnOlderLoadAfterANewerLoadStartedGivesNoMessage() {
        fx.addExampleTwo()
        val page = page()
        records.onRead = {
            page.load(november, ticket = 2)
            records.fail = true
        }

        val late = page.load(october, ticket = 1)
        records.fail = false

        assertNull(late.message)
        assertEquals(november, late.month)
    }

    @Test
    fun aLoadThatStartsWithAnOlderTicketThanTheNewestStartedLoadIsDropped() {
        fx.addExampleTwo()
        val page = page()
        val newer = page.load(november, ticket = 5)

        val older = page.load(october, ticket = 4)

        assertEquals(newer, older)
        assertEquals(november, page.state.month)
    }

    @Test
    fun aLoadThatEndsAfterTheNextPageVisitStartedIsDropped() {
        fx.addExampleTwo()
        val page = page()
        records.onRead = { page.open(october) }

        val late = page.load(october, ticket = 1)

        assertNull(late.content)
        assertNull(page.state.content)
    }

    // ---- the page model as a state machine (round 1 of layer 2) ----
    //
    // State: visit, newestTicket, lastGood (month and charts of the last good load of this visit), type, and the page state (month,
    // content, message). The transitions, each with its own tests below:
    //   T1 open(m)            visit + 1, newestTicket 0, lastGood none; the page state is stored: month m, no content, type 支出, no message.
    //   T2 selectType(t)      only the type changes.
    //   T3 end, newest, good  lastGood = the loaded month; month, content taken; message null (also after a first failure).
    //   T4 end, newest, fail  message with the next serial; with lastGood: its month and charts; without: the asked month, no charts.
    //   T5 end, old ticket    nothing changes, no message.
    //   T6 end, old visit     nothing changes, no message (also when its ticket is the newest ticket of the new visit).
    //   T7 failure, then load T3 or T4 again, in the same month, in another month, and after a switch of the view.
    //   T8 new switch         tickets restart at a number below the old newest ticket; after T1 the first load applies.

    @Test
    fun t1OpenStoresTheFreshStateWithTheGivenMonthAndTheExpenseType() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        page.selectType(ChartType.INCOME)

        val returned = page.open(november)

        val fresh = MonthlyChartsPageState(november, content = null, type = ChartType.EXPENSE, message = null)
        assertEquals(fresh, returned)
        assertEquals(fresh, page.state)
    }

    @Test
    fun t1OpenClearsTheMessageOfTheEarlierVisit() {
        val page = page()
        records.fail = true
        page.load(october, ticket = 1)
        assertEquals(failed, page.state.message)

        val returned = page.open(october)

        assertNull(returned.message)
        assertNull(page.state.message)
    }

    @Test
    fun t1OpenWhileTheEarlierVisitHeldChartsAndAMessageClearsBothAndTheNextFailureKeepsTheSerial() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        records.fail = true
        page.load(november, ticket = 2)
        assertEquals(1L, page.state.message?.serial)

        page.open(october)
        val failure = page.load(october, ticket = 3)

        assertNull(failure.content)
        assertEquals(2L, failure.message?.serial)
    }

    @Test
    fun t2SelectTypeChangesOnlyTheType() {
        fx.addExampleTwo()
        val page = page()
        records.fail = true
        val failedFirst = page.load(november, ticket = 1)

        val state = page.selectType(ChartType.INCOME)

        assertEquals(failedFirst.copy(type = ChartType.INCOME), state)
        assertEquals(state, page.state)
    }

    @Test
    fun t3AGoodLoadAfterAFirstFailureShowsTheChartsOfThatMonthAndClearsTheMessage() {
        fx.addExampleTwo()
        val page = page()
        records.fail = true
        page.load(october, ticket = 1)
        records.fail = false

        val state = page.load(october, ticket = 2)

        assertEquals(october, state.month)
        assertEquals(viewModel().load(october), state.content)
        assertNull(state.message)
        assertEquals(state, page.state)
    }

    @Test
    fun t3AGoodLoadOfAnotherMonthAfterAFirstFailureShowsThatMonthAndClearsTheMessage() {
        fx.addExampleTwo()
        val page = page()
        records.fail = true
        page.load(october, ticket = 1)
        records.fail = false

        val state = page.load(november, ticket = 2)

        assertEquals(november, state.month)
        assertEquals(viewModel().load(november), state.content)
        assertNull(state.message)
    }

    @Test
    fun t3AGoodLoadAfterTwoFirstFailuresStillShowsTheChartsAndClearsTheMessage() {
        fx.addExampleTwo()
        val page = page()
        records.fail = true
        page.load(october, ticket = 1)
        page.load(november, ticket = 2)
        records.fail = false

        val state = page.load(october, ticket = 3)

        assertEquals(viewModel().load(october), state.content)
        assertNull(state.message)
    }

    @Test
    fun t3AGoodLoadAfterAFirstFailureStoresTheLastGoodChartsSoALaterFailureKeepsThem() {
        fx.addExampleTwo()
        val page = page()
        records.fail = true
        page.load(october, ticket = 1)
        records.fail = false
        val good = page.load(october, ticket = 2)
        records.fail = true

        val state = page.load(november, ticket = 3)

        assertEquals(good.content, state.content)
        assertEquals(october, state.month)
        assertEquals(2L, state.message?.serial)
    }

    @Test
    fun t4AFailureAfterTwoGoodMonthsGoesBackToTheSecondGoodMonthAndKeepsItsCharts() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        val second = page.load(november, ticket = 2)
        records.fail = true

        val state = page.load(YearMonth(2026, 12), ticket = 3)

        assertEquals(november, state.month)
        assertEquals("2026/11", state.monthText)
        assertEquals(second.content, state.content)
        assertEquals(failed, state.message)
    }

    @Test
    fun t4AFailureAfterTwoGoodMonthsReturnsTheSwitcherToTheSecondGoodMonth() {
        fx.addExampleTwo()
        val switch = switch()
        switch.settle(MonthlyView.LIST, october, switch.state.loads.getValue(MonthlyView.LIST))
        val page = page()
        switch.select(MonthlyView.CHARTS)
        switch.runChartLoad(page)
        switch.nextMonth()
        switch.runChartLoad(page)
        switch.nextMonth()
        records.fail = true

        val result = switch.runChartLoad(page)

        assertEquals(november, result.month)
        assertEquals(november, switch.state.month)
        assertFalse(switch.state.isLoading)
    }

    @Test
    fun t4AFailureWithoutAGoodLoadInThisVisitIgnoresTheGoodLoadOfTheEarlierVisit() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        page.open(november)
        records.fail = true

        val state = page.load(YearMonth(2026, 12), ticket = 2)

        assertNull(state.content)
        assertEquals(YearMonth(2026, 12), state.month)
    }

    @Test
    fun t5AnOldTicketThatEndsWithAGoodReadChangesNothingAndLeavesTheMessage() {
        fx.addExampleTwo()
        val page = page()
        records.fail = true
        page.load(october, ticket = 5)
        records.fail = false
        val before = page.state

        val old = page.load(november, ticket = 4)

        assertEquals(before, old)
        assertEquals(before, page.state)
        assertEquals(failed, page.state.message)
    }

    @Test
    fun t5AnOldTicketThatEndsWithAFailureChangesNothingAndGivesNoMessage() {
        fx.addExampleTwo()
        val page = page()
        val good = page.load(october, ticket = 5)
        records.fail = true

        val old = page.load(november, ticket = 4)

        assertEquals(good, old)
        assertEquals(good, page.state)
        assertNull(page.state.message)
    }

    @Test
    fun t5AnOldTicketDoesNotLowerTheNewestTicketSoAnEvenOlderLoadIsStillDropped() {
        fx.addExampleTwo()
        val page = page()
        val newest = page.load(november, ticket = 5)
        page.load(october, ticket = 4)

        val older = page.load(october, ticket = 3)

        assertEquals(newest, older)
        assertEquals(november, page.state.month)
    }

    @Test
    fun t6ALoadOfTheEarlierVisitWithTheTicketOfTheNewVisitAppliesNothing() {
        fx.addExampleTwo()
        val page = page()
        // The load of the earlier visit (ticket 2, 2026/10) still reads when the page is entered again; the new visit loads 2026/11 with
        // the same ticket 2 and ends first. The late end of the earlier load must not replace it.
        records.onRead = {
            page.open(november)
            page.load(november, ticket = 2)
        }

        val late = page.load(october, ticket = 2)

        assertEquals(november, late.month)
        assertEquals(viewModel().load(november), late.content)
        assertEquals(late, page.state)
    }

    @Test
    fun t6AFailureOfTheEarlierVisitThatEndsAfterTheNextVisitStartedGivesNoMessage() {
        val page = page()
        records.onRead = {
            page.open(november)
            records.fail = true
        }

        val late = page.load(october, ticket = 1)

        assertNull(late.message)
        assertEquals(november, late.month)
        assertEquals(page.state, late)
    }

    @Test
    fun t7AfterAFirstFailureTheSwitchToTheListAndBackToTheChartsLoadsAndShowsTheCharts() {
        fx.addExampleTwo()
        val switch = switch()
        switch.settle(MonthlyView.LIST, october, switch.state.loads.getValue(MonthlyView.LIST))
        val page = page()
        switch.select(MonthlyView.CHARTS)
        records.fail = true
        switch.runChartLoad(page)
        assertNull(page.state.content)
        switch.select(MonthlyView.LIST)
        switch.settle(MonthlyView.LIST, october, switch.state.loads.getValue(MonthlyView.LIST))
        switch.select(MonthlyView.CHARTS)
        records.fail = false

        val result = switch.runChartLoad(page)

        assertEquals(viewModel().load(october), result.content)
        assertEquals(october, result.month)
        assertNull(result.message)
        assertEquals(october, switch.state.month)
        assertFalse(switch.state.isLoading)
        assertTrue(chartsBody(page.state, switch.state.isLoading) is ChartsBody.Charts)
    }

    @Test
    fun t7AfterAFirstFailureAMonthSwitchOfTheChartsLoadsAndShowsTheChartsOfThatMonth() {
        fx.addExampleTwo()
        val switch = switch()
        switch.settle(MonthlyView.LIST, october, switch.state.loads.getValue(MonthlyView.LIST))
        val page = page()
        switch.select(MonthlyView.CHARTS)
        records.fail = true
        switch.runChartLoad(page)
        switch.nextMonth()
        records.fail = false

        val result = switch.runChartLoad(page)

        assertEquals(november, result.month)
        assertEquals(viewModel().load(november), result.content)
        assertNull(result.message)
        assertEquals(november, switch.state.month)
    }

    @Test
    fun t8ANewSwitchAfterOpenGivesTicketsBelowTheOldNewestTicketAndItsFirstLoadStillShowsTheCharts() {
        fx.addExampleTwo()
        val page = page()
        val first = switch()
        first.select(MonthlyView.CHARTS)
        first.previousMonth()
        first.nextMonth()
        assertEquals(4, first.chartsTicket())
        first.runChartLoad(page)

        page.open(october)
        val second = switch()
        second.select(MonthlyView.CHARTS)
        assertEquals(2, second.chartsTicket())
        val result = second.runChartLoad(page)

        assertEquals(october, result.month)
        assertEquals(viewModel().load(october), result.content)
        assertNull(result.message)
        assertFalse(second.state.isLoading)
        assertTrue(chartsBody(page.state, second.state.isLoading) is ChartsBody.Charts)
    }

    @Test
    fun t8ANewSwitchAfterOpenShowsTheMessageOfItsFirstFailure() {
        val page = page()
        val first = switch()
        first.select(MonthlyView.CHARTS)
        first.nextMonth()
        first.nextMonth()
        records.fail = true
        first.runChartLoad(page)
        assertEquals(1L, page.state.message?.serial)
        page.open(october)
        val second = switch()
        second.select(MonthlyView.CHARTS)

        val result = second.runChartLoad(page)

        assertEquals(2L, result.message?.serial)
        assertEquals(ChartsBody.Unavailable, chartsBody(page.state, second.state.isLoading))
    }

    // ---- what the area of the charts shows ----

    @Test
    fun theAreaShowsLoadingWhileTheChartViewLoadsAlsoWhenChartsAreHeld() {
        fx.addExampleTwo()
        val page = page()
        val state = page.load(october, ticket = 1)

        assertEquals(ChartsBody.Loading, chartsBody(state, loading = true))
        assertEquals(ChartsBody.Loading, chartsBody(page.open(october), loading = true))
    }

    @Test
    fun theAreaShowsTheChartsOnceTheLoadEnded() {
        fx.addExampleTwo()
        val page = page()
        val state = page.load(october, ticket = 1)

        val body = chartsBody(state, loading = false)

        assertEquals(ChartsBody.Charts(requireNotNull(state.content), ChartType.EXPENSE), body)
    }

    @Test
    fun theAreaShowsNoChartsAfterAFirstLoadThatFailed() {
        val page = page()
        records.fail = true
        val state = page.load(october, ticket = 1)

        assertEquals(ChartsBody.Unavailable, chartsBody(state, loading = false))
    }

    @Test
    fun theAreaKeepsTheLastChartsAfterALaterFailure() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        records.fail = true
        val state = page.load(november, ticket = 2)

        val body = chartsBody(state, loading = false)

        assertTrue(body is ChartsBody.Charts)
        assertEquals(state.content, (body as ChartsBody.Charts).state)
    }

    @Test
    fun theAreaHoldsTheTypeAndTheRingThatWereSelected() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        val state = page.selectType(ChartType.INCOME)

        val body = chartsBody(state, loading = false)

        assertTrue(body is ChartsBody.Charts)
        assertEquals(ChartType.INCOME, (body as ChartsBody.Charts).type)
        assertEquals(listOf("薪資", "其他", "信用卡回饋"), body.ring.blocks.map { it.name })
        assertEquals(state.ring, body.ring)
    }

    @Test
    fun theAreaHoldsTheExpenseRingAgainAfterTheSwitchBack() {
        fx.addExampleTwo()
        val page = page()
        page.load(october, ticket = 1)
        page.selectType(ChartType.INCOME)
        val state = page.selectType(ChartType.EXPENSE)

        val body = chartsBody(state, loading = false) as ChartsBody.Charts

        assertEquals(ChartType.EXPENSE, body.type)
        assertEquals("購物", body.ring.blocks.first().name)
    }

    @Test
    fun aFailingReadOfTheCardsFailsAllThreeChartsSoNoPartOfThemShows() {
        fx.addExampleTwo()
        val failingCards = object : CardRepository by fx.cardRepo {
            override fun getAll(): List<Card> = throw IllegalStateException("cannot read")
        }
        val page = MonthlyChartsPageModel(MonthlyChartsViewModel(fx.service(cards = failingCards)), october)

        val state = page.load(october, ticket = 1)

        assertNull(state.content)
        assertNull(state.ring)
        assertEquals(failed, state.message)
    }

    // ---- with the switch 清單 / 圖表 ----

    private fun MonthlyViewSwitch.chartsTicket(): Int = state.loads.getValue(MonthlyView.CHARTS)

    private fun switch() = MonthlyViewSwitch { CalendarDate(2026, 10, 15) }

    /** What a screen does for the load of the chart view: reads with the ticket of the state, and reports the end with the month of the result. */
    private fun MonthlyViewSwitch.runChartLoad(page: MonthlyChartsPageModel): MonthlyChartsPageState {
        val ticket = chartsTicket()
        val result = page.load(state.month, ticket)
        settle(MonthlyView.CHARTS, result.month, ticket)
        return result
    }

    @Test
    fun theViewSwitchToChartsLoadsTheSelectedMonthAndEndsOnIt() {
        fx.addExampleTwo()
        val switch = switch()
        switch.settle(MonthlyView.LIST, october, switch.state.loads.getValue(MonthlyView.LIST))
        val page = page()

        switch.select(MonthlyView.CHARTS)
        assertTrue(switch.state.isLoading)
        val result = switch.runChartLoad(page)

        assertFalse(switch.state.isLoading)
        assertEquals(october, switch.state.month)
        assertEquals(october, result.month)
        assertNull(page.state.message)
    }

    @Test
    fun aFailedMonthSwitchOfTheChartsReturnsTheSwitcherToTheLastLoadedMonth() {
        fx.addExampleTwo()
        val switch = switch()
        switch.settle(MonthlyView.LIST, october, switch.state.loads.getValue(MonthlyView.LIST))
        val page = page()
        switch.select(MonthlyView.CHARTS)
        val switchedContent = switch.runChartLoad(page).content
        switch.nextMonth()
        records.fail = true

        val result = switch.runChartLoad(page)

        assertEquals(october, switch.state.month)
        assertEquals("2026/10", switch.state.monthText)
        assertEquals(failed, result.message)
        assertEquals(page.state.content, switchedContent)
        assertFalse(switch.state.isLoading)
    }

    @Test
    fun aFirstFailureAfterTheSwitchToChartsKeepsTheSelectedMonthOfTheSwitcher() {
        val switch = switch()
        switch.settle(MonthlyView.LIST, october, switch.state.loads.getValue(MonthlyView.LIST))
        switch.nextMonth()
        switch.settle(MonthlyView.LIST, november, switch.state.loads.getValue(MonthlyView.LIST))
        val page = page()
        switch.select(MonthlyView.CHARTS)
        records.fail = true

        val result = switch.runChartLoad(page)

        assertNull(result.content)
        assertEquals(november, switch.state.month)
        assertFalse(switch.state.isLoading)
    }

    @Test
    fun theMonthIsSharedByTheTwoViewsAndAMonthSwitchOfTheChartsReloadsOnlyTheCharts() {
        fx.addExampleTwo()
        val switch = switch()
        switch.settle(MonthlyView.LIST, october, switch.state.loads.getValue(MonthlyView.LIST))
        val page = page()
        switch.select(MonthlyView.CHARTS)
        switch.runChartLoad(page)

        switch.nextMonth()
        assertEquals(setOf(MonthlyView.CHARTS), switch.state.loading)
        switch.runChartLoad(page)
        switch.select(MonthlyView.LIST)

        assertEquals(november, switch.state.month)
        assertEquals(MonthlyView.LIST, switch.state.view)
    }
}
